package api

import (
	"bytes"
	"context"
	"crypto/tls"
	"crypto/x509"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"strings"
	"time"
)

// Client calls Arbitaja. It sends only the agent key, never the agent's local credentials.
type Client struct {
	base      *url.URL
	key       string
	userAgent string
	http      *http.Client
}

// Options configure a Client.
type Options struct {
	ServerURL string
	Key       string
	ProxyURL  string // empty: HTTPS_PROXY / NO_PROXY from the environment
	CAFile    string
	Version   string
}

// StatusError is a refusal from Arbitaja, with its message.
type StatusError struct {
	Code    int
	Message string
}

func (e *StatusError) Error() string {
	if e.Message == "" {
		return fmt.Sprintf("Arbitaja answered %d", e.Code)
	}
	return fmt.Sprintf("Arbitaja answered %d: %s", e.Code, e.Message)
}

// New builds a Client.
func New(o Options) (*Client, error) {
	base, err := url.Parse(o.ServerURL)
	if err != nil {
		return nil, err
	}
	transport := http.DefaultTransport.(*http.Transport).Clone()
	transport.Proxy = http.ProxyFromEnvironment
	if o.ProxyURL != "" {
		proxy, err := url.Parse(o.ProxyURL)
		if err != nil {
			return nil, err
		}
		transport.Proxy = http.ProxyURL(proxy)
	}
	if o.CAFile != "" {
		pem, err := os.ReadFile(o.CAFile)
		if err != nil {
			return nil, err
		}
		pool, err := x509.SystemCertPool()
		if err != nil {
			pool = x509.NewCertPool()
		}
		if !pool.AppendCertsFromPEM(pem) {
			return nil, fmt.Errorf("no certificate in %s", o.CAFile)
		}
		transport.TLSClientConfig = &tls.Config{RootCAs: pool, MinVersion: tls.VersionTLS12}
	}
	version := o.Version
	if version == "" {
		version = "dev"
	}
	return &Client{
		base:      base,
		key:       o.Key,
		userAgent: "arbitaja-agent/" + version,
		http:      &http.Client{Transport: transport, Timeout: 60 * time.Second},
	}, nil
}

// Fetched is the answer to an assignment request.
type Fetched struct {
	Assignment  *Assignment // nil when not modified
	ETag        string
	NotModified bool
	// ServerTime is Arbitaja's clock when it answered, from the body or the Date header.
	ServerTime time.Time
	// LocalTime is the agent's clock at the same moment (the middle of the request).
	LocalTime time.Time
}

// Assignment fetches the assignment; with etag set, an unchanged one answers 304.
func (c *Client) Assignment(ctx context.Context, etag string) (Fetched, error) {
	req, err := c.request(ctx, http.MethodGet, "v2/scoring/agent/assignment", nil)
	if err != nil {
		return Fetched{}, err
	}
	if etag != "" {
		req.Header.Set("If-None-Match", etag)
	}
	sent := time.Now()
	resp, err := c.http.Do(req)
	if err != nil {
		return Fetched{}, err
	}
	defer resp.Body.Close()
	received := time.Now()
	f := Fetched{LocalTime: sent.Add(received.Sub(sent) / 2), ETag: etag}
	if date, err := http.ParseTime(resp.Header.Get("Date")); err == nil {
		f.ServerTime = date
	}
	switch resp.StatusCode {
	case http.StatusNotModified:
		f.NotModified = true
		return f, nil
	case http.StatusOK:
	default:
		return Fetched{}, statusError(resp)
	}
	var a Assignment
	if err := json.NewDecoder(io.LimitReader(resp.Body, 64<<20)).Decode(&a); err != nil {
		return Fetched{}, fmt.Errorf("reading the assignment: %w", err)
	}
	f.Assignment = &a
	f.ETag = resp.Header.Get("ETag")
	if !a.ServerTime.IsZero() {
		f.ServerTime = a.ServerTime
	}
	return f, nil
}

// Report sends at most MaxBatch outcomes and returns Arbitaja's answer for each.
func (c *Client) Report(ctx context.Context, outcomes []Outcome) ([]OutcomeResult, error) {
	if len(outcomes) > MaxBatch {
		return nil, fmt.Errorf("at most %d outcomes per report", MaxBatch)
	}
	body, err := json.Marshal(struct {
		Outcomes []Outcome `json:"outcomes"`
	}{outcomes})
	if err != nil {
		return nil, err
	}
	req, err := c.request(ctx, http.MethodPost, "v2/scoring/agent/outcomes", bytes.NewReader(body))
	if err != nil {
		return nil, err
	}
	req.Header.Set("Content-Type", "application/json")
	resp, err := c.http.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return nil, statusError(resp)
	}
	var answer struct {
		Results []OutcomeResult `json:"results"`
	}
	if err := json.NewDecoder(io.LimitReader(resp.Body, 16<<20)).Decode(&answer); err != nil {
		return nil, fmt.Errorf("reading the report answer: %w", err)
	}
	return answer.Results, nil
}

func (c *Client) request(ctx context.Context, method, path string, body io.Reader) (*http.Request, error) {
	req, err := http.NewRequestWithContext(ctx, method, c.base.JoinPath(path).String(), body)
	if err != nil {
		return nil, err
	}
	req.Header.Set("X-API-KEY", c.key)
	req.Header.Set("User-Agent", c.userAgent)
	req.Header.Set("Accept", "application/json")
	return req, nil
}

func statusError(resp *http.Response) error {
	raw, _ := io.ReadAll(io.LimitReader(resp.Body, 64<<10))
	var body struct {
		Message string `json:"message"`
	}
	if json.Unmarshal(raw, &body) != nil || body.Message == "" {
		body.Message = strings.TrimSpace(string(raw))
		if len(body.Message) > 200 {
			body.Message = body.Message[:200]
		}
	}
	return &StatusError{Code: resp.StatusCode, Message: body.Message}
}

// IsRefusal reports whether err is Arbitaja refusing the agent (401/403), as opposed to a network error.
func IsRefusal(err error) bool {
	var status *StatusError
	return errors.As(err, &status) && (status.Code == http.StatusUnauthorized || status.Code == http.StatusForbidden)
}
