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

## Optional Bluetooth X Track

When the user opts in, the HTTP object includes an additional string field `bleService`, a random UUID v4. Associate it locally with the existing `uuid` after a successful read. Clear the association when a successful response omits it. A timeout leaves the association intact. Turning the Bluetooth option off and back on generates a new UUID.

The connectable BLE advertisement includes both the standard Battery Service UUID `180F` and the random 128-bit service UUID. The latter identifies a second primary service with a read-only protocol version characteristic `782e1f1c-88fa-4982-af09-8fccf6718a5b` (one byte, currently 1). Check for both services before reading the standard Battery Level characteristic `2A19`. It returns one unsigned byte from 0 to 100. Disconnect after reading. The percentage is read over GATT and is not included in the advertisement. Use HTTP for charging status.

The identifier is public and linkable while enabled. It is not a credential. Any nearby BLE client can read the percentage without pairing. The scan response includes the Android system Bluetooth name when it fits (up to 29 UTF-8 bytes). It is separate from the editable HTTP display name. If the name is missing or too long, the two service UUIDs remain available. The Helper never sends the Android ID over BLE. Bluetooth sharing continues without Wi-Fi. Pausing sharing stops both transports.

## Availability and privacy

When no valid battery reading is available, the server returns HTTP 503. Pausing sharing or losing Wi-Fi shuts down the HTTP listener and DNS-SD advertisement. A request during shutdown may also return 503. Treat an unavailable device as offline and retain the last valid reading with its original timestamp.

Discovery and HTTP have no authentication or encryption. Anyone with network access to the listener can request the data. Use a trusted network and redact device identifiers when filing issues.
