module github.com/exclavenetwork/sing-juicity

go 1.26.0

retract (
	v0.2.0 // upstream sing-quic v0.6.4 has disappeared
	v0.1.0-beta.5
	v0.1.0-beta.4
)

require (
	github.com/sagernet/quic-go v0.66.0-sing-box-mod.1.0.20261130042949-65dfae751cb1
	github.com/sagernet/sing v0.9.7-0.20261130041551-abc96ebc087c
	github.com/sagernet/sing-quic v0.7.2-0.20261130062013-fc401f541d5e
)

require (
	github.com/andybalholm/brotli v1.0.6 // indirect
	github.com/klauspost/compress v1.17.9 // indirect
	github.com/metacubex/utls v1.8.7 // indirect
	github.com/quic-go/qpack v0.6.0 // indirect
	golang.org/x/crypto v0.54.0 // indirect
	golang.org/x/exp v0.0.0-20250911091902-df9299821621 // indirect
	golang.org/x/net v0.56.0 // indirect
	golang.org/x/sys v0.47.0 // indirect
	golang.org/x/text v0.40.0 // indirect
)
