// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"encoding/binary"
	"net/netip"
	"syscall"
)

// Consult the kernel's temporary-address bit; guessing from the IID could hide
// an actual change to a stable IPv6 address. On failure the caller uses full IPs.
func temporaryUplinkAddresses() map[uplinkAddressKey]bool {
	data, err := syscall.NetlinkRIB(syscall.RTM_GETADDR, syscall.AF_INET6)
	if err != nil {
		return nil
	}
	messages, err := syscall.ParseNetlinkMessage(data)
	if err != nil {
		return nil
	}
	result := make(map[uplinkAddressKey]bool)
	for _, message := range messages {
		d := message.Data
		if message.Header.Type != syscall.RTM_NEWADDR || len(d) < syscall.SizeofIfAddrmsg || d[0] != syscall.AF_INET6 {
			continue
		}
		attrs, err := syscall.ParseNetlinkRouteAttr(&message)
		if err != nil {
			continue
		}
		flags := uint32(d[2])
		var address, local netip.Addr
		for _, attr := range attrs {
			switch attr.Attr.Type {
			case 8: // IFA_FLAGS extends and supersedes ifaddrmsg.ifa_flags.
				if len(attr.Value) >= 4 {
					flags = binary.NativeEndian.Uint32(attr.Value)
				}
			case syscall.IFA_ADDRESS:
				address, _ = netip.AddrFromSlice(attr.Value)
			case syscall.IFA_LOCAL:
				local, _ = netip.AddrFromSlice(attr.Value)
			}
		}
		if local.IsValid() {
			address = local
		}
		if address.Is6() && flags&syscall.IFA_F_TEMPORARY != 0 {
			result[uplinkAddressKey{index: int(binary.NativeEndian.Uint32(d[4:8])), ip: address}] = true
		}
	}
	return result
}
