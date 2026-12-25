# Setup Sync's server

A small Cloudflare Worker with one D1 database. It keeps each person's setup **locked on their own device before it is sent**, and passes the key between their devices without being able to open it. A copy of the whole database shows no playlist, login, setting, profile name or device name.

Not deployed yet, and the app doesn't use it yet.

- **Test:** `npm test` (needs Node 22.13 or newer, nothing to install)
- **Deploy:** `npm run deploy`; for test builds of the app, `npm run deploy:test`

## First time

1. `npx wrangler@4 login`
2. `npx wrangler@4 d1 create nuvio-launcher-sync`, and put the ID it prints in `wrangler.jsonc`. The same for `nuvio-launcher-sync-test`.
3. `npx wrangler@4 secret put OWNER_SECRET` (and again with `--env test`): 40 or more random characters. **Keep a copy in a password manager.** Without the same secret no account finds its saved setup again when it adds a device.
4. `npm run deploy`

Test builds use the test server only: their signing key is public in this repository.

## What it knows

| It keeps | It doesn't keep |
|---|---|
| The Nuvio account's ID, scrambled with `OWNER_SECRET` | The ID itself, the email address, the login |
| Each device's public key, and the last day it synced | Names of devices or profiles |
| Locked records, their size and version | The key, the recovery code, or anything that opens them |
| Hashes of proofs made from the key and the code | The proofs |

Addresses are counted by Cloudflare to stop floods, not stored. Request logs are off (`observability`); leave them off. Cloudflare can rewind the database for up to 30 days, so something deleted is really gone after that.

## Asking

Every request is JSON and carries `x-time` (milliseconds) and `x-signature`: the device's P-256 key (ECDSA, SHA-256, 64 bytes `r` then `s`, base64url) over these lines, joined with `\n`:

```
host
METHOD
/path
x-time
base64url(SHA-256(body))
```

Devices the server knows also send `x-device`. The two rows marked *login* send `Authorization: Bearer <Nuvio access token>` instead. Everything binary is base64url without `=`. A refusal is `{"error": "..."}`; `clock` also has `now`, for a TV whose clock is wrong.

| Request | Who | Sends | Gets |
|---|---|---|---|
| `POST /v1/devices` | *login* | `signKey`, `hello`? | `device`, `expiresAt`; 404 `nothing-saved` |
| `POST /v1/vaults` | *login* | `signKey`, `keyProof`, `codeProof`?, `wrappedKey`?, `startOver`? | `device`, `epoch`, `change` |
| `GET /v1/join` | waiting | | `reply`, `key`, `expiresAt` |
| `PUT /v1/join/reveal` | waiting | `reveal` | |
| `POST /v1/join/code` | waiting | `codeProof` | `wrappedKey`, `epoch` |
| `POST /v1/join/finish` | waiting | `keyProof` | |
| `GET /v1/state` | in | | `epoch`, `change`, `hasCode`, `eraseAt`, `records`, `waiting`, `key` |
| `PUT /v1/devices/<id>/reply` | in | `reply` | |
| `PUT /v1/devices/<id>/key` | in | `key` | |
| `DELETE /v1/devices/<id>` | in | | refuses a waiting device |
| `GET /v1/records/<name>` | in | | `version`, `epoch`, `body` |
| `PUT /v1/records/<name>` | in | `from`, `version`, `epoch`, `body` | 409 `changed`: read, combine, try again |
| `PUT /v1/code` | in | `epoch`, `codeProof`, `wrappedKey` | |
| `POST /v1/key` | in | `epoch`, `change`, `keyProof`, `codeProof`?, `wrappedKey`?, `keys`, `records` | takes out every device not in `keys` |
| `POST /v1/keep` | in | | undoes someone's Start Over |
| `DELETE /v1/vault` | in | | erases everything now |

Records: `shared` (the setup, up to 1.9 million characters; the copy before the last save is `shared.previous`), `devices` (the list of devices), and `device.<id>` (one device's own choices, up to 200,000).

## What the app must do

The server can't check these, and the promise rests on them.

- **Key:** 32 random bytes made on the first device. From it, with HKDF-SHA-256 and a different label each: the record key and `keyProof` (32 bytes).
- **Recovery code:** 128 random bits. From it, the same way: the key that wraps the sync key, and `codeProof`. Never let someone pick their own code.
- **Records:** compress, pad to a fixed step, then AES-256-GCM with a new random nonce. Bind the record's name, version and epoch into it, and refuse a record whose version is lower than the last one seen.
- **Adding by QR code:** the waiting device shows its ID, its public key for receiving, and 32 random bytes that never go to the server. The phone seals the key for that public key together with those bytes, so neither side can be fooled by the server.
- **Adding from TV to TV:** `hello` is a hash of the new device's public key and a random number. `reply` is the other TV's public key and its own random number. Only then `reveal` opens the hash. Both show six digits made from all four, and the person compares them. The approving TV checks `reveal` against `hello` first.
- **Changing the key** (removing a device): take the other devices' public keys from the locked `devices` record, **never from the server**, which could add one of its own. Lock the new key with the old one inside the seal, so the others know it came from a device of theirs.
- **After a Nuvio password change or a new login:** nothing. Sync doesn't depend on either.

## Limits

20 devices, 3 waiting at a time for 10 minutes, and 3 Start Overs in seven days. A Nuvio login is checked against Nuvio's published key and must be unexpired. While it is valid, someone who had taken over this server could use a login sent at that moment, so the app sends it only for the two *login* requests.
