<!-- KIWI: provisional Android profile, packed on a PC, not run on a phone yet -->
# Torchlight II (`010090400D366000`)

Update 1.0.5 (v327680) over the base game, SDK 8.2.0. Runic Games' engine on NVN, FMOD audio; modules `main` (30 MB of text, 111 MB of bss), `subsdk0` (the movie library) and `sdk`. The NPDM declares no system resource; main sets a heap of at most the pool less 64 MB less its bss, so the profile uses the 4 GB layout. Plays from the user's own dump; this profile is provisional and has not been run on a phone.

## What it needs

| Setting | Where | Why |
|---|---|---|
| 4 GB layout: `mem_reserve 0x100000000`, `mem_alias 0x10000000`, `mem_stack 0x10000000`, `app_pool 0xCD500000` | [`game.tsv`](game.tsv) | 256 MB alias, 256 MB stacks, 3.25 GB heap region; `sys_resource 0` because the NPDM declares none |
| `pad_layout full` | `game.tsv` | a 3D action RPG: camera on the right stick |

## Files and shaders

- The RomFS is 257 files (1.88 GB): `PROGRAMS` (64 `.NVN` GLSLC outputs and `CONSOLE_SHADERS.PROGRAM`), `PAKS` (`DATA.PAK` and five more, 1.31 GB, Torchlight's own archive), `MOVIES` (90 H.264 MP4, 0.18 GB), `MUSIC` (77 Ogg Vorbis, 0.36 GB) and `CONSOLELOC`.
- The shaders are GLSLC outputs: **64 programs**, 28 vertex, 32 pixel and 4 compute. The split pairs the single-stage vertex programs with a pixel-shader cover; the Android Vulkan library holds 74 modules, every one valid for `spirv-val` (0.7 MB).
- The `.PAK` archives have no reader here; the split found the shaders in `PROGRAMS`, and the map's 64 keys are the whole set the PC tool found. A PAK reader, if one is needed, is open.

## Rewriter

- `main`'s jump table at `main+0x19e0a6c` has its table base copied to `x0` while the `ldrsw` indexes the original (`mov x0,x18; ldrsw x18,[x18,x13,lsl #2]; add x18,x18,x0`). `patch_nso.py` now recognizes that form; the rewrite finishes with 6,371 plain sites, 17 spin waits and 2 `br x18` tables, and a 292,872-byte patch area.
- The game's `sdk` and `subsdk0` rewrite as they are; no profile cuts or observation gates.

## Android

- The profile is `bring-up` in [`readiness.tsv`](readiness.tsv): the library needs `feature.shaderDrawParameters` for its 28 vertex modules; no compute shared memory over Vulkan's minimum.
- A pack made from the 1.0.5 update NSP (v327680) on a PC is 58.4 MiB: `main`, `subsdk0` and `sdk` rewritten with `--target android`, the 64 shaders translated and all valid. It has not been run on a phone; the SDK 8 NVN object sizes and service layouts are the first things to check against a run.

## Open

- First phone run: system driver and Turnip, the title, character creation, the first dungeon and a save. The readiness row and the frame rate are open.
- The PAKS format is unread; if a draw uses shaders that are not among the 64 `PROGRAMS` outputs, they are missing.
- FMOD audio and the H.264 movies have not been run here.
