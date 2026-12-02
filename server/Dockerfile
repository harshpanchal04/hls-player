FROM golang:1.24 AS build
WORKDIR /src
COPY go.mod ./
RUN go mod download
COPY . .
RUN CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o /out/server .

FROM gcr.io/distroless/static-debian12:nonroot
COPY --from=build /out/server /server
EXPOSE 8080
VOLUME /data
USER nonroot:nonroot
ENTRYPOINT ["/server", "-addr", ":8080", "-data", "/data/progress.json"]
