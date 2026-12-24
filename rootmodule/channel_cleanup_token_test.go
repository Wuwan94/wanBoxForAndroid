package module

import (
	"net/http"
	"os"
	"path/filepath"
	"testing"
)

func TestChannelStopRemovesOwnChannelFile(t *testing.T) {
	path := filepath.Join(t.TempDir(), "channel.json")
	if err := jsonWrite(path, channelFile{Port: 1111, Token: "tok-old", PID: 1}); err != nil {
		t.Fatal(err)
	}
	cs := &channelServer{file: path, token: "tok-old", server: &http.Server{}}
	cs.stop()
	if _, err := os.Stat(path); err == nil {
		t.Fatal("channel.json owned by this server should be removed on stop")
	}
}

func TestChannelOldServerDoesNotDeleteNewServerChannelFile(t *testing.T) {
	path := filepath.Join(t.TempDir(), "channel.json")
	if err := jsonWrite(path, channelFile{Port: 1111, Token: "tok-old", PID: 1}); err != nil {
		t.Fatal(err)
	}
	oldCs := &channelServer{file: path, token: "tok-old", server: &http.Server{}}
	// New server starts and atomically rewrites channel.json before old server's ctx/stop cleanup runs.
	if err := jsonWrite(path, channelFile{Port: 2222, Token: "tok-new", PID: 2}); err != nil {
		t.Fatal(err)
	}
	oldCs.stop()
	var cur channelFile
	if err := readJSON(path, &cur, 4<<10); err != nil {
		t.Fatalf("old server deleted new server's channel.json: %v", err)
	}
	if cur.Token != "tok-new" || cur.Port != 2222 {
		t.Fatalf("channel.json content corrupted: %+v", cur)
	}
}
