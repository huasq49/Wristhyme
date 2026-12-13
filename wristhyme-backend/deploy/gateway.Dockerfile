# SPDX-License-Identifier: AGPL-3.0-or-later
# The helper metadata protocol is derived from guohuiyuan/music-lib (AGPL-3.0).
FROM golang:1.25.1-alpine AS helper
WORKDIR /src
COPY gateway/netease_search.go .
RUN CGO_ENABLED=0 go build -trimpath -o /netease-search netease_search.go
FROM python:3.12-alpine
WORKDIR /app
COPY gateway/ /app/
COPY --from=helper /netease-search /app/netease-search
ENV PYTHONDONTWRITEBYTECODE=1
USER 1000:1000
CMD ["python", "-B", "/app/server.py"]
