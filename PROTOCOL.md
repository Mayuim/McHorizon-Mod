# MC Horizons gun protocol (v1)

MCEvents → mod, plugin channel **`mchorizon:gun`**. The message body is UTF-8 JSON, no length prefix.
Sent by `dev.mcevents.game.paintball.GunSync` in [MCEVENT](https://github.com/Mayuim/MCEVENT), only to
players whose client registered the channel (the mod does this automatically, and the server uses it to
check the mod is installed).

Every field is optional; a message can carry several.

| Field | Meaning |
|---|---|
| `"aim": true/false` | You're aiming down sights (left-click toggle). Sneaking with a gun also aims on the client. |
| `"zoom": <level>` | Zoom level of the held gun while aiming (rifle 2, pistol 1, more with a scope). View = 1 / (1 + 0.25 × level). |
| `"shot": true` | You just fired: play the recoil kick. |
| `"reload": <ticks>` | A reload started that lasts this many ticks. `0` = reload finished or cancelled. |
| `"left": <ticks>` | With `reload`: ticks still to go (for a reload already in progress). |
| `"pads": {...}` | Boost pad settings, sent when you join: `enabled`, `jumpCarpet`, `launchCarpet`, `jumpPower`, `launchUp`, `launchDelay`, `launchForward`, `launchLift`. The mod then launches you itself the instant you touch a jump/launch pad. |
| `"reset": true` | Forget everything (sent when you leave a game). |

Paint guns are recognized by the item tag MCEvents puts on them:
`minecraft:custom_data` → `PublicBukkitValues` → `"mcevents:paint_gun": "RIFLE" | "PISTOL"`.

# Avalanche, drawn by the mod (`mchorizon:avalanche`)

Server to client, UTF-8 JSON, no length prefix. Registering the channel tells the server the mod can draw Avalanche.
The server hides its own snowball displays from players who have it; hits are still decided by the server.

- `{"start":{"b1":"minecraft:snow_block","b2":"minecraft:powder_snow","ax":true,"down":1,"delay":1}}`: a game started.
  `ax` true = downhill is along X, `down` is +1 or -1, `delay` = ticks the mod plays behind.
- `{"t":123,"b":[[id,x,y,z,r,angle,giant],...]}`: every tick, every snowball (centre, radius, roll angle, 1 = giant).
  A snowball missing from the list is gone.
- `{"end":true}`: the game ended, remove every snowball.

