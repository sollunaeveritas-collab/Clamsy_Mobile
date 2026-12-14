# Third-party notices

## hev-socks5-tunnel

Clumsy Mobile uses the Android AAR from [heiher/hev-socks5-tunnel](https://github.com/heiher/hev-socks5-tunnel), pinned to release **2.21.0**. It provides the native TUN-to-SOCKS5 bridge and is distributed under the MIT License.

The AAR is downloaded during CI or by running `scripts/prepare-native.sh` / `scripts/prepare-native.ps1`. The app does not bundle a remote SOCKS5 server. It runs its own local SOCKS5 endpoint on loopback.
