// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"io"
	"net"
	"net/http"
	"strconv"
	"strings"
	"time"
)

// clashProxySelector is the top-level selector tag the manager always builds
// into module configs (see ConfigBuilder: buildSelector is forced on).
const clashProxySelector = "proxy"

// profileTagFile is staged via the snapshot Files channel under files/
// (not the strict Snapshot schema) so older modules accept new snapshots.
const profileTagFile = "profile_tags.json"

// ProfileTag is the runtime identity of one selectable node.
type ProfileTag struct {
	Tag  string `json:"tag"`
	Name string `json:"name"`
}

// ProfileTags returns only the tag mapping staged with the currently running generation.
// It is read-only and never asks the Clash API to switch the active selector.
func (r *Runtime) ProfileTags() (map[string]string, error) {
	st, err := r.ProfileStatus()
	return st.ProfileTags, err
}

// ProfileStatus reads the running identity and its tags under one runtime lock.
func (r *Runtime) ProfileStatus() (State, error) {
	var st State
	result := make(map[string]string)
	err := r.withLock(func() error {
		st = r.Status()
		if st.Phase != "connected" || st.RunningRevision == "" {
			return errors.New("module_not_running")
		}
		var tags map[string]ProfileTag
		if e := readJSON(r.path("generations", st.RunningRevision, "files", profileTagFile), &tags, 1<<20); e != nil {
			return errors.New("node_tag_not_found")
		}
		for id, tag := range tags {
			profileID, e := strconv.ParseInt(id, 10, 64)
			if e != nil || profileID <= 0 || strconv.FormatInt(profileID, 10) != id ||
				tag.Tag == "" || len(tag.Tag) > 256 || strings.IndexFunc(tag.Tag, func(r rune) bool { return r < 0x20 || r == 0x7f }) >= 0 {
				continue
			}
			result[id] = tag.Tag
		}
		if len(result) == 0 {
			return errors.New("node_tag_not_found")
		}
		st.ProfileTags = result
		return nil
	})
	return st, err
}

// SelectNode hot-switches the running core to another node without restart.
// It moves the top-level "proxy" selector through the config's own Clash API,
// then confirms the switch by reading the selector back. The persisted manager
// selection is the source of truth; this only changes runtime state.
// Any failure must make the caller fall back to a full config apply.
func (r *Runtime) SelectNode(ctx context.Context, profileID int64) error {
	if profileID <= 0 {
		return errors.New("arguments_invalid")
	}
	started := time.Now()
	return r.withLock(func() error {
		st := r.Status()
		if st.Phase != "connected" {
			return errors.New("module_not_running")
		}
		rev := st.RunningRevision
		if rev == "" {
			return errors.New("module_not_running")
		}
		var tags map[string]ProfileTag
		if e := readJSON(r.path("generations", rev, "files", profileTagFile), &tags, 1<<20); e != nil {
			return errors.New("node_tag_not_found")
		}
		pt, ok := tags[strconv.FormatInt(profileID, 10)]
		if !ok || pt.Tag == "" {
			return errors.New("node_tag_not_found")
		}
		var cfg struct {
			Experimental struct {
				ClashAPI *struct {
					ExternalController string `json:"external_controller"`
					Secret             string `json:"secret"`
				} `json:"clash_api"`
			} `json:"experimental"`
		}
		if e := readJSON(r.path("generations", rev, "run", "config.json"), &cfg, MaxConfigBytes); e != nil {
			return errors.New("clash_api_disabled")
		}
		api := cfg.Experimental.ClashAPI
		if api == nil || api.ExternalController == "" {
			return errors.New("clash_api_disabled")
		}
		_, port, e := net.SplitHostPort(api.ExternalController)
		if e != nil || port == "" {
			return errors.New("clash_api_disabled")
		}
		// Always dial loopback: the API never binds wider for the hot-switch path.
		base := "http://127.0.0.1:" + port
		// @author 雾晚: short per-attempt timeout with retry. A transient Clash API
		// hiccup must not escalate into a full core restart (TUN rebuild).
		client := &http.Client{Timeout: 2 * time.Second}
		call := func(method, url string, body []byte) (int, []byte, error) {
			var reader io.Reader
			if body != nil {
				reader = bytes.NewReader(body)
			}
			req, e := http.NewRequestWithContext(ctx, method, url, reader)
			if e != nil {
				return 0, nil, e
			}
			if api.Secret != "" {
				req.Header.Set("Authorization", "Bearer "+api.Secret)
			}
			if body != nil {
				req.Header.Set("Content-Type", "application/json")
			}
			resp, e := client.Do(req)
			if e != nil {
				return 0, nil, e
			}
			defer resp.Body.Close()
			data, e := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
			if e != nil {
				return 0, nil, e
			}
			return resp.StatusCode, data, nil
		}
		// Read the selector first: only selector outbounds accept a runtime switch.
		// URLTest / loadbalance groups keep the previous full-apply path.
		code, data, e := call(http.MethodGet, base+"/proxies/"+clashProxySelector, nil)
		if e != nil || code != http.StatusOK {
			return errors.New("node_select_failed")
		}
		var current struct {
			Type string `json:"type"`
			Now  string `json:"now"`
		}
		if e := json.Unmarshal(data, &current); e != nil {
			return errors.New("node_select_failed")
		}
		if !strings.EqualFold(current.Type, "selector") {
			return errors.New("node_select_unsupported")
		}
		if current.Now == pt.Tag {
			// Already on target: still confirm below, no PUT needed.
		} else {
			body, _ := json.Marshal(map[string]string{"name": pt.Tag})
			switched := false
			for attempt := 0; attempt < 3; attempt++ {
				if attempt > 0 {
					select {
					case <-ctx.Done():
						return ctx.Err()
					case <-time.After(200 * time.Millisecond):
					}
				}
				code, _, e = call(http.MethodPut, base+"/proxies/"+clashProxySelector, body)
				if e == nil && (code == http.StatusOK || code == http.StatusNoContent) {
					switched = true
					break
				}
			}
			if !switched {
				return errors.New("node_select_failed")
			}
		}
		// Confirm the switch with a bounded read-back; retry once on mismatch
		// (a racing switch is idempotent, re-PUT is safe).
		var confirmed struct {
			Now string `json:"now"`
		}
		confirmedOK := false
		for attempt := 0; attempt < 2; attempt++ {
			code, data, e = call(http.MethodGet, base+"/proxies/"+clashProxySelector, nil)
			if e == nil && code == http.StatusOK &&
				json.Unmarshal(data, &confirmed) == nil && confirmed.Now == pt.Tag {
				confirmedOK = true
				break
			}
			select {
			case <-ctx.Done():
				return ctx.Err()
			case <-time.After(200 * time.Millisecond):
			}
		}
		if !confirmedOK {
			return errors.New("node_select_not_confirmed")
		}
		// Publish the actually running node for UI/notifications; the manager's
		// persisted selection stays the source of truth for the next apply.
		var s State
		if e := readJSON(r.path("state.json"), &s, 1<<20); e == nil {
			s.ProfileID = profileID
			if pt.Name != "" {
				s.ProfileName = pt.Name
			}
			if err := hotSwitchStateWriteJSON(r.path("state.json"), s); err != nil {
				r.recordEvent("node_hot_switch_state_write_failed")
			}
		}
		r.recordEvent("node_hot_switched")
		// @author 雾晚 (phase 2): "code:<number>" is now an accepted event format
		// (it was silently dropped by the old ^[a-z_]+$ check).
		r.recordEvent("node_hot_switch_ms:" + strconv.FormatInt(time.Since(started).Milliseconds(), 10))
		return nil
	})
}

// Unexported test seam for state.json persistence failure injection (same pattern as installValidate).
var hotSwitchStateWriteJSON = jsonWrite
