package main

type Video struct {
	ID           string `json:"id"`
	Title        string `json:"title"`
	HLSURL       string `json:"hls_url"`
	DurationMS   int64  `json:"duration_ms"`
	ThumbnailURL string `json:"thumbnail_url"`
}

var catalog = []Video{
	{ID: "bbb", Title: "Big Buck Bunny (Mux test stream)", HLSURL: "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"},
	{ID: "bipbop", Title: "Apple BipBop advanced (fMP4)", HLSURL: "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8"},
	// Same stream through tools/throttle on the host, for measurements under a controlled link rate.
	{ID: "bipbop-throttled", Title: "Apple BipBop via local throttle proxy", HLSURL: "http://10.0.2.2:9090/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8"},
	{ID: "tos", Title: "Tears of Steel (Unified Streaming)", HLSURL: "https://demo.unified-streaming.com/k8s/features/stable/video/tears-of-steel/tears-of-steel.ism/.m3u8"},
}

func videoExists(id string) bool {
	for _, v := range catalog {
		if v.ID == id {
			return true
		}
	}
	return false
}
