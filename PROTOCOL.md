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


# Walls, client-side (mchorizon:walls)

MCEvents → mod, plugin channel **`mchorizon:walls`**, UTF-8 JSON. Registering this channel tells the server the mod
can play Walls on the client; the server only uses this mode when every player has it (setting `client-sim`).

The server still decides the walls; the mod plays its timeline back `delay` ticks behind and does the visuals
(client-only block displays), collision (client-only barrier blocks) and knockback itself. The server only steps in
if someone stays inside a wall it knows they saw.

| Message | Meaning |
|---|---|
| `{"start": {axisX, axisMin, axisMax, crossMin, floorY, width, height, thick, rise, delay}}` | A Walls game starts: lane geometry. Tick 0. |
| `{"t": <tick>, "f": <0..1>, "ops": [...]}` | One per server tick, in order. `f` = how far the moving walls are toward their next block. |
| `{"end": true}` | Game over: remove everything. |

Ops (in order within a tick): `{"sp": {id, plane, dir, mul, hold, block, special?, glow?, rows: ["0101..", ...]}}` spawn
(rows bottom to top, `1` = solid), `{"pl": {"<id>": plane}}` new planes, `{"rm": id}` remove, `{"sh": {id, rows}}`
new shape, `{"fl": id}` flash white (shapeshifter warning), `{"kb": strength}` knockback strength.
