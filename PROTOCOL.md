# Battery sharing protocol

[AllMyBatteries Android Helper](README.md) publishes one DNS-SD service on an IPv4 Wi-Fi interface while sharing is enabled. Clients can discover a device without knowing its IP address.

| Field | Value |
| --- | --- |
| DNS-SD type | `_amb-battery._tcp.local.` |
| Instance | `AMB_<id>` |
| Host | `AMB_<id>.local.` |
| Port | `10868` |
| TXT | `path=/battery` |

Resolve the SRV record and host, then request `GET /battery` over HTTP. Resolve again when network addresses change. AllMyBatteries also uses the host and fixed port above for previously saved devices. Use a stable, unique ID that is safe in a host label. The Android app uses the system Android ID, which can change when the signing key or user changes.

## Successful read

HTTP 200 returns a UTF-8 JSON object with `Cache-Control: no-store`. The example uses a fictional ID.

```json
{
  "deviceName": "Living room tablet",
  "uuid": "0123456789abcdef",
  "model": "Example tablet",
  "type": "Android",
  "batteryLevel": 76,
  "isCharging": true
}
```

The first four fields are strings. The Android picker matches the case-sensitive type `Android`. The UUID field contains the same ID as the service name without its prefix. Use the UUID for identity because the display name is editable. Battery level is an integer from 0 to 100. The charging flag is a JSON boolean and includes the fully charged state.

## Availability and privacy

When no valid battery reading is available, the server returns HTTP 503. Pausing sharing or losing Wi-Fi shuts down the listener and advertisement. A request during shutdown may also return 503. Treat an unavailable device as offline and retain the last valid reading with its original timestamp.

Discovery and HTTP have no authentication or encryption. Anyone with network access to the listener can request the data. Use a trusted network and redact device identifiers when filing issues.
