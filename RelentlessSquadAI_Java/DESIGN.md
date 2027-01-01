# Design Notes — Relentless Squad AI 0.4.0

## Design priorities

1. Keep vanilla combat identities; add tactical role goals rather than flat stat inflation.
2. Four interchangeable squad slots per player. No elite-only slot.
3. Changes of role and inefficient-member replacement must occur behind cover, not in view.
4. Temporary movement modifiers are scoped to the exact Goal that needs them and removed on stop.
5. Creeper breach uses vanilla fuse/explosion and respects `mobGriefing`.

## Roster model

- One server-side manager tick per second.
- A weighted ordinary pool contains adult zombie, baby zombie, skeleton and spider. Creeper and drowned are added when contextually relevant.
- One ordinary slot is reviewed every 30 seconds. Only one slot changes at a time; a changed type is first sent through tactical retreat.
- Witch, size-4 slime, enderman and nighttime phantom are elite candidates. Each successful elite selection puts that player's elite pool on a five-minute cooldown. There is no dedicated elite slot.
- Elite members preserve their type when redeployed.

## Role goals

- Adult zombie: escort a non-zombie ally, prioritizing witch and ranged/elite allies; use +30% temporary movement speed while escorting or closing a long gap. End the boost when the protected ally or zombie is within roughly 9.5 blocks of the player.
- Baby zombie: keep the existing unarmed flank role.
- Skeleton: when exposed, navigate to a screened firing point with +18% movement speed during that movement only, then return to vanilla shooting. Aim/accuracy remains vanilla.
- Spider: no escort goal. Find a screened overhead anchor, approach a hidden floor point, then briefly latch to the underside (no gravity) while concealed; release when the player is within 6 blocks. If a suitable ceiling cannot be found, vanilla behavior continues.
- Creeper: detect solid destructible blocks between creeper and player, stage on the near side and ignite using vanilla fuse. Very high blast-resistance blocks are excluded. Friendly-fire protection is applied to mob victims.
- Drowned: join the roster after approximately three consecutive seconds of player water exposure; gain a +12% movement-speed modifier only while touching/submerged in water.
- Witch: elite. Vanilla thrown-potion combat remains; a support goal refreshes short buffs on nearby allies and a hit-and-run goal creates distance when the player closes.
- Slime, enderman and phantom retain their specialist behavior.

## Tactical redeployment

A member becomes a candidate when it is more than 14 blocks from its owner and has failed to close distance for about six seconds, has been idle on navigation, has not recently damaged the player, and is not already in combat range. Nearby allies can shorten the allowed stall window. The mob is assigned a screened floor position, its target is cleared, and it navigates there. It is only discarded after line of sight is broken and it has reached the cover area, followed by a short hidden wait. A replacement spawns after a further delay at an unseen position. No visible despawn fallback is used.

## Fortification / creeper response

- Track recent player block breaks and accepted player placements in bounded in-memory maps.
- A player-made roof above a recently dug narrow three-level shaft is a high-confidence immediate trigger; other structures still require stationary samples and horizontal enclosure checks.
- Creeper obstruction search accepts any solid, destructible block on the approach ray, not only recognized building materials. Blocks with blast resistance of 1200 or higher are excluded.

## Validation boundary

A true Fabric Loom build requires Gradle plus downloadable Minecraft, Yarn and Fabric dependencies. Runtime behavior requires a Minecraft 1.21.1 Fabric instance. Do not label the source ZIP as a built or tested mod JAR until those steps pass.
