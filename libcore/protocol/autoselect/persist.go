package autoselect

import (
	"encoding/json"
	"os"
	"path/filepath"
	"sync"
	"time"
)

const (
	persistedCacheFileName = "autoselect_cache.json"
	persistedMaxAge        = 24 * time.Hour
)

type persistedSiteRecord struct {
	SiteKey     string `json:"s"`
	NodeTag     string `json:"n"`
	UpdatedAtMs int64  `json:"t"`
}

type persistedGroupState struct {
	ActiveTag     string                `json:"active_tag,omitempty"`
	SelectionMode string                `json:"selection_mode,omitempty"`
	Delays        map[string]uint16     `json:"delays,omitempty"`
	Sites         []persistedSiteRecord `json:"sites,omitempty"`
	SavedAtMs     int64                 `json:"saved_at_ms,omitempty"`
}

type persistedCacheRoot struct {
	Groups map[string]persistedGroupState `json:"groups"`
}

var (
	persistCacheMu           sync.Mutex
	persistCacheFileOverride string
)

func cacheFilePath() string {
	if persistCacheFileOverride != "" {
		return persistCacheFileOverride
	}
	return persistedCacheFileName
}

func loadPersistedGroupState(cacheKey string, now time.Time) (persistedGroupState, bool) {
	if cacheKey == "" {
		return persistedGroupState{}, false
	}
	persistCacheMu.Lock()
	defer persistCacheMu.Unlock()

	raw, err := os.ReadFile(cacheFilePath())
	if err != nil || len(raw) == 0 {
		return persistedGroupState{}, false
	}
	var root persistedCacheRoot
	if err := json.Unmarshal(raw, &root); err != nil || len(root.Groups) == 0 {
		return persistedGroupState{}, false
	}
	st, ok := root.Groups[cacheKey]
	if !ok || !persistedStateFresh(st.SavedAtMs, now) {
		return persistedGroupState{}, false
	}
	return st, true
}

func persistedStateFresh(savedAtMs int64, now time.Time) bool {
	if savedAtMs <= 0 || savedAtMs > now.UnixMilli() {
		return false // zero/clock-skew future timestamps are untrusted, not immortal.
	}
	return now.Sub(time.UnixMilli(savedAtMs)) <= persistedMaxAge
}

func savePersistedGroupState(cacheKey string, state persistedGroupState) {
	if cacheKey == "" {
		return
	}
	persistCacheMu.Lock()
	defer persistCacheMu.Unlock()

	path := cacheFilePath()
	root := persistedCacheRoot{
		Groups: make(map[string]persistedGroupState),
	}
	if raw, err := os.ReadFile(path); err == nil && len(raw) > 0 {
		_ = json.Unmarshal(raw, &root)
		if root.Groups == nil {
			root.Groups = make(map[string]persistedGroupState)
		}
	}
	now := time.Now()
	for key, existing := range root.Groups {
		if !persistedStateFresh(existing.SavedAtMs, now) {
			delete(root.Groups, key)
		}
	}
	root.Groups[cacheKey] = state
	// Keep the cache bounded: retain the newest 64 groups by save time.
	if len(root.Groups) > 64 {
		type groupAge struct {
			key string
			at  int64
		}
		ages := make([]groupAge, 0, len(root.Groups))
		for key, existing := range root.Groups {
			ages = append(ages, groupAge{key, existing.SavedAtMs})
		}
		for i := 0; i < len(ages); i++ {
			for j := i + 1; j < len(ages); j++ {
				if ages[j].at > ages[i].at {
					ages[i], ages[j] = ages[j], ages[i]
				}
			}
		}
		for _, old := range ages[64:] {
			delete(root.Groups, old.key)
		}
	}

	encoded, err := json.Marshal(root)
	if err != nil {
		return
	}
	dir := filepath.Dir(path)
	if dir != "" && dir != "." {
		_ = os.MkdirAll(dir, 0755)
	}
	tmp, err := os.CreateTemp(dir, filepath.Base(path)+".tmp-*")
	if err != nil {
		return
	}
	tmpPath := tmp.Name()
	if err := tmp.Chmod(0600); err == nil {
		_, err = tmp.Write(encoded)
	}
	if closeErr := tmp.Close(); err == nil {
		err = closeErr
	}
	if err == nil {
		err = os.Rename(tmpPath, path)
	}
	if err != nil {
		_ = os.Remove(tmpPath)
	}
}
