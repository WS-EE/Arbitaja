package runner

import (
	"encoding/json"
	"errors"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"slices"
	"strconv"
	"strings"
	"sync"
	"testing"

	"github.com/WS-EE/arbitaja/app/agent/internal/api"
)

func sendReports(t *testing.T, queue []api.Outcome, status func(int64, []api.Outcome) int) (accepted, pending []api.Outcome, err error) {
	t.Helper()
	var mu sync.Mutex
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		var body struct{ Outcomes []api.Outcome }
		if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
			t.Error(err)
			w.WriteHeader(http.StatusBadRequest)
			return
		}
		mu.Lock()
		defer mu.Unlock()
		if code := status(r.ContentLength, body.Outcomes); code != http.StatusOK {
			w.WriteHeader(code)
			return
		}
		accepted = append(accepted, body.Outcomes...)
		results := make([]api.OutcomeResult, len(body.Outcomes))
		for i, o := range body.Outcomes {
			results[i] = api.OutcomeResult{RunID: o.RunID, Status: "recorded"}
		}
		json.NewEncoder(w).Encode(map[string]any{"results": results})
	}))
	client, err := api.New(api.Options{ServerURL: server.URL, Key: "test"})
	if err != nil {
		server.Close()
		t.Fatal(err)
	}
	pending, err = NewReporter(client, slog.New(slog.DiscardHandler)).send(t.Context(), queue)
	server.Close()
	return accepted, pending, err
}

func TestReporterSplitsLargeReportsWithoutBlockingLaterOutcomes(t *testing.T) {
	queue := make([]api.Outcome, api.MaxBatch+1)
	for i := range queue {
		queue[i].RunID = strconv.Itoa(i)
		if i < api.MaxBatch {
			queue[i].Stdout = strings.Repeat("<td>ok</td>\n", 350)[:ReportedOutput]
		}
	}
	accepted, pending, err := sendReports(t, queue, func(size int64, _ []api.Outcome) int {
		if size > 1<<20 {
			return http.StatusRequestEntityTooLarge
		}
		return http.StatusOK
	})
	if err != nil || len(pending) != 0 || !slices.Equal(accepted, queue) {
		t.Fatalf("got %d accepted, %d pending, err %v, want the entire queue in order", len(accepted), len(pending), err)
	}
}

func TestReporterKeepsOnlyUnsentOutcomesAfterSplit(t *testing.T) {
	queue := []api.Outcome{{RunID: "a"}, {RunID: "b"}, {RunID: "c"}, {RunID: "d"}}
	accepted, pending, err := sendReports(t, queue, func(_ int64, batch []api.Outcome) int {
		if len(batch) > 2 {
			return http.StatusRequestEntityTooLarge
		}
		if batch[0].RunID == "c" {
			return http.StatusServiceUnavailable
		}
		return http.StatusOK
	})
	var status *api.StatusError
	if !errors.As(err, &status) || status.Code != http.StatusServiceUnavailable ||
		!slices.Equal(accepted, queue[:2]) || !slices.Equal(pending, queue[2:]) {
		t.Fatalf("accepted %v, pending %v, err %v", accepted, pending, err)
	}
}

func TestReporterSkipsOnlyAnOutcomeTooLargeOnItsOwn(t *testing.T) {
	queue := []api.Outcome{{RunID: "a"}, {RunID: "b", Stderr: strings.Repeat("X", ReportedOutput)}, {RunID: "c"}}
	accepted, pending, err := sendReports(t, queue, func(size int64, _ []api.Outcome) int {
		if size > 1024 {
			return http.StatusRequestEntityTooLarge
		}
		return http.StatusOK
	})
	if err != nil || len(pending) != 0 || !slices.Equal(accepted, []api.Outcome{queue[0], queue[2]}) {
		t.Fatalf("got %d accepted, %d pending, err %v, want only a and c", len(accepted), len(pending), err)
	}
}
