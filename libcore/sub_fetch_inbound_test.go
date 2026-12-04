// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package libcore

import (
	"bufio"
	"context"
	"encoding/base64"
	"fmt"
	"net"
	"net/http"
	"strings"
	"testing"
	"time"

	"github.com/sagernet/sing-box"
	"github.com/sagernet/sing-box/option"
	"github.com/sagernet/sing/service"
)

// A1: the dedicated subscription fetch inbound must require credentials, and the
// UID gate must fail closed. This starts a real mixed inbound instead of matching
// strings in the generated JSON. @author 雾晚

func freeLoopbackPort(t *testing.T) int {
	t.Helper()
	listener, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer listener.Close()
	return listener.Addr().(*net.TCPAddr).Port
}

func startSubFetchBox(t *testing.T, config string) *box.Box {
	t.Helper()
	ctx := box.Context(
		context.Background(),
		nekoboxAndroidInboundRegistry(), nekoboxAndroidProviderRegistry(),
		nekoboxAndroidOutboundRegistry(),
		nekoboxAndroidEndpointRegistry(),
		nekoboxAndroidDNSTransportRegistry(nil),
		nekoboxAndroidServiceRegistry(),
		nekoboxAndroidCertificateProviderRegistry(),
	)
	ctx = service.ContextWithDefaultRegistry(ctx)
	var options option.Options
	if err := options.UnmarshalJSONContext(ctx, []byte(config)); err != nil {
		t.Fatal(err)
	}
	instance, err := box.New(box.Options{Options: options, Context: ctx})
	if err != nil {
		t.Fatal(err)
	}
	if err := instance.Start(); err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = instance.Close() })
	return instance
}

// proxyStatus sends one absolute-form HTTP proxy request and returns the status
// code, or -1 when the peer sent no status line.
func proxyStatus(t *testing.T, port int, authorization, target string) int {
	t.Helper()
	conn, err := net.DialTimeout("tcp", fmt.Sprintf("127.0.0.1:%d", port), 3*time.Second)
	if err != nil {
		t.Fatalf("dial: %v", err)
	}
	defer conn.Close()
	_ = conn.SetDeadline(time.Now().Add(5 * time.Second))
	request := "GET http://" + target + "/ HTTP/1.1\r\nHost: " + target + "\r\nProxy-Connection: close\r\n"
	if authorization != "" {
		request += "Proxy-Authorization: " + authorization + "\r\n"
	}
	request += "\r\n"
	if _, err := conn.Write([]byte(request)); err != nil {
		t.Fatalf("write: %v", err)
	}
	line, err := bufio.NewReader(conn).ReadString('\n')
	if err != nil {
		return -1
	}
	fields := strings.Fields(strings.TrimSpace(line))
	if len(fields) < 2 || !strings.HasPrefix(fields[0], "HTTP/") {
		return -1
	}
	var code int
	if _, err := fmt.Sscanf(fields[1], "%d", &code); err != nil {
		return -1
	}
	return code
}

func TestSubscriptionFetchInboundRequiresCredentials(t *testing.T) {
	port := freeLoopbackPort(t)
	config := fmt.Sprintf(`{
  "log":{"disabled":true},
  "dns":{"servers":[{"type":"local","tag":"resolver"}],"final":"resolver"},
  "inbounds":[{"type":"mixed","tag":"sub-fetch-in","listen":"127.0.0.1","listen_port":%d,
    "users":[{"username":"generation-user","password":"generation-pass"}]}],
  "outbounds":[{"type":"direct","tag":"direct"}],
  "route":{"default_domain_resolver":"resolver","rules":[
      {"inbound":["sub-fetch-in"],"outbound":"direct"}
    ],"final":"direct"}
}`, port)
	startSubFetchBox(t, config)
	time.Sleep(300 * time.Millisecond)

	basic := "Basic " + base64.StdEncoding.EncodeToString([]byte("generation-user:generation-pass"))
	wrong := "Basic " + base64.StdEncoding.EncodeToString([]byte("generation-user:not-the-password"))

	if code := proxyStatus(t, port, "", "127.0.0.1:1"); code != 407 {
		t.Fatalf("unauthenticated request status = %d, want 407", code)
	}
	if code := proxyStatus(t, port, wrong, "127.0.0.1:1"); code != 407 {
		t.Fatalf("wrong-credential request status = %d, want 407", code)
	}
	if code := proxyStatus(t, port, basic, "127.0.0.1:1"); code == 407 || code == -1 {
		t.Fatalf("authenticated request status = %d, want a routed answer", code)
	}
}

func TestSubscriptionFetchInboundFailsClosedOnUnknownUid(t *testing.T) {
	target := freeLoopbackPort(t)
	server := &http.Server{
		Addr: fmt.Sprintf("127.0.0.1:%d", target),
		Handler: http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			w.WriteHeader(200)
			_, _ = w.Write([]byte("live-target"))
		}),
	}
	go func() { _ = server.ListenAndServe() }()
	t.Cleanup(func() { _ = server.Close() })
	time.Sleep(200 * time.Millisecond)

	basic := "Basic " + base64.StdEncoding.EncodeToString([]byte("generation-user:generation-pass"))
	live := fmt.Sprintf("127.0.0.1:%d", target)

	// Control: without the UID gate the same credentials reach the destination.
	openPort := freeLoopbackPort(t)
	startSubFetchBox(t, fmt.Sprintf(`{
  "log":{"disabled":true},
  "dns":{"servers":[{"type":"local","tag":"resolver"}],"final":"resolver"},
  "inbounds":[{"type":"mixed","tag":"sub-fetch-in","listen":"127.0.0.1","listen_port":%d,
    "users":[{"username":"generation-user","password":"generation-pass"}]}],
  "outbounds":[{"type":"direct","tag":"direct"}],
  "route":{"default_domain_resolver":"resolver","rules":[
      {"inbound":["sub-fetch-in"],"outbound":"direct"}
    ],"final":"direct"}
}`, openPort))
	time.Sleep(300 * time.Millisecond)
	if code := proxyStatus(t, openPort, basic, live); code != 200 {
		t.Fatalf("control instance status = %d, want 200 (gate must be the only difference)", code)
	}

	// Gated: a UID that is not the caller's must be rejected even with valid
	// credentials, and the sentinel probe must still be answered locally.
	gatedPort := freeLoopbackPort(t)
	startSubFetchBox(t, fmt.Sprintf(`{
  "log":{"disabled":true},
  "dns":{"servers":[{"type":"local","tag":"resolver"}],"final":"resolver"},
  "inbounds":[{"type":"mixed","tag":"sub-fetch-in","listen":"127.0.0.1","listen_port":%d,
    "users":[{"username":"generation-user","password":"generation-pass"}]}],
  "outbounds":[{"type":"direct","tag":"direct"}],
  "route":{"default_domain_resolver":"resolver","rules":[
      {"inbound":["sub-fetch-in"],"user_id":[987654],"ip_cidr":["127.0.0.1/32"],"outbound":"direct"},
      {"inbound":["sub-fetch-in"],"user_id":[987654],"outbound":"direct"},
      {"inbound":["sub-fetch-in"],"action":"reject"}
    ],"final":"direct"}
}`, gatedPort))
	time.Sleep(300 * time.Millisecond)

	if code := proxyStatus(t, gatedPort, basic, live); code == 200 {
		t.Fatal("a UID that is not the manager's reached the destination: the gate is not fail-closed")
	}
	if code := proxyStatus(t, gatedPort, basic, "127.0.0.1:1"); code == 407 || code == -1 {
		t.Fatalf("sentinel probe status = %d, want a routed answer so the preflight can trust the peer", code)
	}
	if code := proxyStatus(t, gatedPort, "", live); code != 407 {
		t.Fatalf("unauthenticated gated request status = %d, want 407", code)
	}
}
