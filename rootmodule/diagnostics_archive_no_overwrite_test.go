package module

import (
	"archive/tar"
	"compress/gzip"
	"io"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestWriteDiagnosticsArchiveRefusesOverwriteAndCleansTemp(t *testing.T) {
	dir := t.TempDir()
	dest := filepath.Join(dir, "wanbox-diagnostics.zip")
	original := []byte("PREEXISTING-ARCHIVE")
	if err := os.WriteFile(dest, original, 0600); err != nil {
		t.Fatal(err)
	}
	err := writeDiagnosticsArchive(dest, nil, []diagnosticsEntry{{name: "a.txt", content: []byte("hello")}})
	if err == nil {
		t.Fatal("writeDiagnosticsArchive must refuse to overwrite an existing dest file")
	}
	got, readErr := os.ReadFile(dest)
	if readErr != nil || string(got) != string(original) {
		t.Fatalf("existing dest was clobbered: content=%q err=%v", got, readErr)
	}
	leftovers, _ := filepath.Glob(filepath.Join(dir, ".diagnostics-*"))
	if len(leftovers) != 0 {
		t.Fatalf("temporary diagnostics files leaked: %v", leftovers)
	}
}

func TestWriteDiagnosticsArchiveWritesFreshArchiveAtomically(t *testing.T) {
	dir := t.TempDir()
	dest := filepath.Join(dir, "fresh-diagnostics.tar.gz")
	err := writeDiagnosticsArchive(dest, nil, []diagnosticsEntry{{name: "a.txt", content: []byte("hello")}})
	if err != nil {
		t.Fatalf("fresh diagnostics write failed: %v", err)
	}
	f, err := os.Open(dest)
	if err != nil {
		t.Fatal(err)
	}
	defer f.Close()
	gz, err := gzip.NewReader(f)
	if err != nil {
		t.Fatalf("not valid gzip after atomic publish: %v", err)
	}
	defer gz.Close()
	tr := tar.NewReader(gz)
	hdr, err := tr.Next()
	if err != nil || hdr.Name != "a.txt" {
		t.Fatalf("unexpected tar header: %+v err=%v", hdr, err)
	}
	body, _ := io.ReadAll(tr)
	if strings.TrimSpace(string(body)) != "hello" {
		t.Fatalf("unexpected tar body: %q", body)
	}
}
