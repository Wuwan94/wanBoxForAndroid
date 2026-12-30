package libcore

import (
	"io"
	"os"

	"github.com/ulikunitz/xz"
)

func Unxz(archive string, path string) error {
	i, err := os.Open(archive)
	if err != nil {
		return err
	}
	r, err := xz.NewReader(i)
	if err != nil {
		i.Close()
		return err
	}
	o, err := os.Create(path)
	if err != nil {
		i.Close()
		return err
	}
	_, err = io.Copy(o, r)
	_ = i.Close()
	// B1/O2: 输出文件必须关闭，且关闭错误不得丢弃（否则解压失败会被静默吞掉）。
	if closeErr := o.Close(); err == nil {
		err = closeErr
	}
	return err
}
