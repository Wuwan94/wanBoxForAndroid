// @author 雾晚
package libcore

import (
	"context"
	"encoding/json"
	"fmt"
	"os"
	"path/filepath"
	"time"
)

// rootAmneziaWGAdapter 是 App 侧 ConfigBuilder 为每个 AWG 外部跳生成的
// 本地回环桥参数，经快照边车 files/amneziawg.json 下发（主连接），
// 或经节点测试请求边车下发（URL/速度测试会话）。字段与 App 侧
// RootModuleClient 边车 JSON 一致。
type rootAmneziaWGAdapter struct {
	Port     int    `json:"port"`
	Password string `json:"password"`
	Prepare  bool   `json:"prepare"`
	Config   string `json:"config"`
}

// rootAmneziaWGSession 是 rootbox 进程内托管的 AWG 本地回环桥集合。
// 桥的监听由本进程持有，隧道按 prepare 语义急切或惰性建立；
// AmneziaWG 本身不是 VPN/TUN，不引入任何 Android VpnService 路径。
type rootAmneziaWGSession struct {
	instances []*AmneziaWGInstance
	prepare   []bool
}

// rootAmneziaWGPathCandidates 按优先级列出边车候选路径：
// 主连接的 config.json 位于代际目录的 run/ 下、边车在同级 files/ 下；
// 旧式独立测试也使用此查找；私有会话则只读自身的边车。
// 调用方 Chdir 到 config 目录后 cwd 相对路径作为兜底。
func rootAmneziaWGPathCandidates(configPath string) []string {
	dir := filepath.Dir(configPath)
	raw := []string{
		filepath.Join(dir, "files", "amneziawg.json"),
		filepath.Join(dir, "..", "files", "amneziawg.json"),
		filepath.Join("files", "amneziawg.json"),
		filepath.Join("..", "files", "amneziawg.json"),
	}
	seen := map[string]bool{}
	candidates := raw[:0]
	for _, p := range raw {
		clean := filepath.Clean(p)
		if seen[clean] {
			continue
		}
		seen[clean] = true
		candidates = append(candidates, clean)
	}
	return candidates
}

func validateRootAmneziaWGAdapters(adapters []rootAmneziaWGAdapter) error {
	for _, a := range adapters {
		if a.Port < 1 || a.Port > 65535 || a.Password == "" || a.Config == "" || !json.Valid([]byte(a.Config)) {
			return fmt.Errorf("amneziawg adapter invalid")
		}
	}
	return nil
}

// loadRootAmneziaWGAdapters 读取边车（若存在）。边车缺失是正常形态
// （无 AWG 节点的配置），返回空列表且无错误；边车存在但损坏必须报错，
// 不能静默跳过，否则 AWG 跳会以无桥监听的方式误启动。
func loadRootAmneziaWGAdapters(configPath string) ([]rootAmneziaWGAdapter, error) {
	for _, path := range rootAmneziaWGPathCandidates(configPath) {
		adapters, err := readRootAmneziaWGSidecar(path)
		if os.IsNotExist(err) {
			continue
		}
		return adapters, err
	}
	return nil, nil
}

func readRootAmneziaWGSidecar(path string) ([]rootAmneziaWGAdapter, error) {
	data, err := os.ReadFile(path)
	if err != nil {
		return nil, err
	}
	var adapters []rootAmneziaWGAdapter
	if err := json.Unmarshal(data, &adapters); err != nil {
		return nil, fmt.Errorf("amneziawg sidecar invalid: %w", err)
	}
	if err := validateRootAmneziaWGAdapters(adapters); err != nil {
		return nil, err
	}
	return adapters, nil
}

func startRootAmneziaWGSession(adapters []rootAmneziaWGAdapter, prepareOverride *bool) (*rootAmneziaWGSession, error) {
	session := &rootAmneziaWGSession{}
	for _, a := range adapters {
		prepare := a.Prepare
		if prepareOverride != nil {
			prepare = *prepareOverride
		}
		instance, err := StartAmneziaWG(a.Config, int32(a.Port), a.Password, prepare)
		if err != nil {
			session.Close()
			return nil, fmt.Errorf("amneziawg adapter start failed: %w", err)
		}
		session.instances = append(session.instances, instance)
		session.prepare = append(session.prepare, prepare)
	}
	return session, nil
}

// startRootAmneziaWGFromConfig 在 instance.Start()（映射入站已监听）之后
// 启动边车所列的桥；prepareOverride 非空时覆盖边车中的 prepare。
func startRootAmneziaWGFromConfig(configPath string, prepareOverride *bool) (*rootAmneziaWGSession, error) {
	adapters, err := loadRootAmneziaWGAdapters(configPath)
	if err != nil {
		return nil, err
	}
	if len(adapters) == 0 {
		return nil, nil
	}
	return startRootAmneziaWGSession(adapters, prepareOverride)
}

func (s *rootAmneziaWGSession) Close() {
	if s == nil {
		return
	}
	for _, instance := range s.instances {
		_ = instance.Close()
	}
}

// awaitPrepare 按顺序等待每个 prepare 桥握手完成：pending 状态由 AWG 引擎
// 自行重传，轮询只读固定状态码；非 pending 的失败状态立即返回错误，
// 超时返回错误，ctx 取消（退出信号）优先。主连接用 12 秒，
// 独立 URL 测试由调用方传入 8–10 秒钳制值。
func (s *rootAmneziaWGSession) awaitPrepare(ctx context.Context, timeout time.Duration) error {
	if s == nil {
		return nil
	}
	for i, instance := range s.instances {
		if !s.prepare[i] {
			continue
		}
		if err := awaitRootAmneziaWGHandshake(ctx, instance, timeout); err != nil {
			return err
		}
	}
	return nil
}

func awaitRootAmneziaWGHandshake(ctx context.Context, instance *AmneziaWGInstance, timeout time.Duration) error {
	deadline := time.Now().Add(timeout)
	for {
		select {
		case <-ctx.Done():
			return ctx.Err()
		default:
		}
		status := instance.PollHandshake()
		switch status {
		case "confirmed":
			return nil
		case "pending", "pending_tx", "pending_rx":
		default:
			return fmt.Errorf("amneziawg handshake stopped: %s", status)
		}
		if time.Now().After(deadline) {
			return fmt.Errorf("amneziawg handshake timeout: %s", status)
		}
		select {
		case <-ctx.Done():
			return ctx.Err()
		case <-time.After(125 * time.Millisecond):
		}
	}
}
