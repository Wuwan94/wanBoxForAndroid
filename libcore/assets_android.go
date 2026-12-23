//go:build android && !rootmodule

package libcore

import (
	"fmt"
	"io"
	"log"
	"os"
	"path/filepath"
	"strconv"

	"golang.org/x/mobile/asset"
)

func extractAssets() {
	useOfficialAssets := intfNB4A.UseOfficialAssets()

	extract := func(name string) {
		err := extractAssetName(name, useOfficialAssets)
		if err != nil {
			// B1/O2: 日志必须写本次解压的资产名，不是写死的 geoipDat。
			log.Println("Extract", name, "failed:", err)
		}
	}

	extract(geoipDat)
	extract(geositeDat)
	// @author 雾晚 (size-budget): yacd 网页面板已整体移除，不再有 yacd 资产需要落地。
}

// EnsureGeoAssets extracts bundled geoip.db / geosite.db on demand if still
// missing (PR-3 SmartRouteRules 经 Libcore.ensureGeoAssets 调用；与上游同名导出，
// wanBox 无上游的 extraction-wait 同步原语，直接走既有 extractAssetName）。
func EnsureGeoAssets() {
	if externalAssetsPath == "" || intfNB4A == nil {
		return
	}
	for _, name := range []string{geoipDat, geositeDat} {
		dstPath := filepath.Join(externalAssetsPath, name)
		if info, err := os.Stat(dstPath); err == nil && !info.IsDir() && info.Size() > 0 {
			continue
		}
		if err := extractAssetName(name, intfNB4A.UseOfficialAssets()); err != nil {
			log.Println("On-demand extract", name, "failed:", err)
		}
	}
}

// 这里解压的是 apk 里面的
func extractAssetName(name string, useOfficialAssets bool) error {
	// 支持非官方源的，就是 replaceable，放 Android 目录
	// 不支持非官方源的，就放 file 目录
	replaceable := true

	var version string
	var apkPrefix string
	switch name {
	case geoipDat:
		version = geoipVersion
		apkPrefix = apkAssetPrefixSingBox
	case geositeDat:
		version = geositeVersion
		apkPrefix = apkAssetPrefixSingBox
	}

	var dir string
	if !replaceable {
		dir = internalAssetsPath
	} else {
		dir = externalAssetsPath
	}
	dstName := dir + name

	var localVersion string
	var assetVersion string

	// loadAssetVersion from APK
	loadAssetVersion := func() error {
		av, err := asset.Open(apkPrefix + version)
		if err != nil {
			return fmt.Errorf("open version in assets: %v", err)
		}
		b, err := io.ReadAll(av)
		av.Close()
		if err != nil {
			return fmt.Errorf("read internal version: %v", err)
		}
		assetVersion = string(b)
		return nil
	}
	if err := loadAssetVersion(); err != nil {
		return err
	}

	var doExtract bool

	if _, err := os.Stat(dstName); err != nil {
		// assetFileMissing
		doExtract = true
	} else if useOfficialAssets || !replaceable {
		// 官方源升级
		b, err := os.ReadFile(dir + version)
		if err != nil {
			// versionFileMissing
			doExtract = true
			// B1/O2: 清理的是 dir 下的版本文件，不是当前工作目录下的同名路径。
			_ = os.RemoveAll(dir + version)
		} else {
			localVersion = string(b)
			if localVersion == "Custom" {
				doExtract = false
			} else {
				av, err := strconv.ParseUint(assetVersion, 10, 64)
				if err != nil {
					doExtract = assetVersion != localVersion
				} else {
					lv, err := strconv.ParseUint(localVersion, 10, 64)
					doExtract = err != nil || av > lv
				}
			}
		}
	} else {
		//非官方源不升级
	}

	if !doExtract {
		return nil
	}

	extractXz := func(f asset.File) error {
		tmpXzName := dstName + ".xz"
		err := extractAsset(f, tmpXzName)
		if err == nil {
			err = Unxz(tmpXzName, dstName)
			os.Remove(tmpXzName)
		}
		if err != nil {
			return fmt.Errorf("extract xz: %v", err)
		}
		return nil
	}

	f, err := asset.Open(apkPrefix + name + ".xz")
	if err != nil {
		// B1/O2: 缺少压缩资产也必须失败，不能继续写版本文件假装已解压。
		return fmt.Errorf("open asset xz %s: %w", name, err)
	}
	if err := extractXz(f); err != nil {
		return err
	}

	o, err := os.Create(dir + version)
	if err != nil {
		return fmt.Errorf("create version: %v", err)
	}
	_, err = io.WriteString(o, assetVersion)
	o.Close()
	return err
}

func extractAsset(i asset.File, path string) error {
	defer i.Close()
	o, err := os.Create(path)
	if err != nil {
		return err
	}
	defer o.Close()
	_, err = io.Copy(o, i)
	if err == nil {
		log.Println("Extract >>", path)
	}
	return err
}
