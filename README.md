<div align="center">

<img src="docs/cover.png" alt="获得回响" width="100%">

# 获得回响 · Echoes of the End

A **survival** mod that turns up the difficulty — and the fun — for Minecraft **1.21.1** (Fabric), inspired by the Chinese web novel 《十日终焉》 (*Ten Days to the End*).

34 Echoes · 40 Advancements · Single-player & multiplayer

</div>

---

## What it is

A difficulty layer, not a power creep. Every ability here is **paid for out of your Sanity** — the harder you lean on Echoes, the less room you have to recover, and the harsher the rest of the game becomes.

You carry a pool of **Sanity** (max 1000). Turning on an **Echo** grants a unique active skill, but every active Echo drains sanity for as long as it runs. Sanity regenerates out of combat — barely at all while one is still on. Push it too low and your vision distorts; push it past the floor and you die, taking every Echo with you.

## Core loop

- **Sanity** — +8 / 2s with no Echo active, only +2 / 2s while one is on. At ≤100 you can no longer open new Echoes; at ≤-50 you die and lose everything.
- **34 Echoes** — all sustained, all cost sanity, each with its own active skill. `I` opens the Echo wheel, `C` the skill wheel, `Z` casts. Up to 5 active at once, and some pairs are mutually exclusive — you have to choose.
- **Echo Eyes** — dropped by hostile mobs. Eat one to unlock its Echo. You can also **feed them to mobs**, granting those mobs the same powers. They will use them against you.
- **Grafting & the Madman** — stack Echoes onto one body, or gamble on temporary ones that vanish on death. Grafted mobs turn hostile toward you.
- **Sacrifice** — tear an Echo out of your own wheel for an emergency boost, paying in health and creeping blindness.
- **Bell of Echoes** — a world structure that reveals everything currently echoing within 128 blocks. Including you.

## Install

Fabric Loader `0.19.5+`, Fabric API, Minecraft `1.21.1`. Drop the jar into `.minecraft/mods`. Client and server must run the same jar.

Optional: Patchouli, for the in-game guide.

## Version note

Renumbered in November 2026. The old `2.9.49` release corresponds to **v1.0**; the current release is **v2.0**.

The mod was also renamed: **终焉回响 → 获得回响**. The internal mod id `shirizhongyan` and package names are unchanged, so existing worlds, configs and advancement progress keep working.

## License & attribution

Released under **MIT**. Use it, modify it, redistribute it, ship it inside modpacks — **closed-source forks included**.

The one condition: keep the author credit **"Shirizhongyan"** and link back to this repository.

---

<div align="center">
<sub>获得回响 · Shirizhongyan</sub>
</div>
