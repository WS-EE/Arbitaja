# Scoring agent image (spec 0023): the static binary plus the tools local checks usually need.
# Build from app/agent:  docker build -t arbitaja-agent .
FROM docker.io/library/golang:1.27.5-bookworm AS build
WORKDIR /src
COPY go.mod go.sum ./
RUN go mod download
COPY . .
ARG VERSION=dev
RUN CGO_ENABLED=0 go build -trimpath -ldflags "-s -w -X main.version=${VERSION}" -o /out/arbitaja-agent ./cmd/arbitaja-agent

FROM docker.io/library/alpine:3.25.0
# Tools for local checks; add what your scripts need.
RUN apk add --no-cache ca-certificates bash curl bind-tools netcat-openbsd python3 \
 && adduser -D -H -u 10001 agent \
 && mkdir -p /var/lib/arbitaja-agent && chown agent:agent /var/lib/arbitaja-agent
COPY --from=build /out/arbitaja-agent /usr/local/bin/arbitaja-agent
# Runs unprivileged, so local checks do too. Mount the configuration, the key and the SSH files read-only;
# /var/lib/arbitaja-agent is writable, for the host keys learned under host_key_checking accept-new.
VOLUME /var/lib/arbitaja-agent
USER agent
ENTRYPOINT ["/usr/local/bin/arbitaja-agent"]
CMD ["-config", "/etc/arbitaja-agent/config.json"]
