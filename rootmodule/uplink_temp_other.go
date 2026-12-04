//go:build !linux

// SPDX-License-Identifier: GPL-3.0-or-later
package module

func temporaryUplinkAddresses() map[uplinkAddressKey]bool { return nil }
