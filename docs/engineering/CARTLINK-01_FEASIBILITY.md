# CARTLINK — contextual reference companions

## Product boundary · 14 December 2026

CL-03 through CL-05 supersede the earlier feasibility-only assessment. Showcase, independent game promotion, extension marketplaces, game modification and third-party installation are retired. PokeDeck is the sole approved companion. Its [free website](https://pokecartdex.vercel.app/) and standalone Trainer, Kids and Rogue modes remain independent. The web source lives in safetyblade/pokecartdex. No second deployment, paid service or embedded web bundle is required.

## Session

The shared game host offers PokeDeck for matching Pokémon titles or a manual generation assigned in cartridge management. Rules use generations 1–9 or Auto. The Manager controls network access. JUNIOR in-game access is denied. A shortcut requests the existing game menu, which releases held inputs before switching activities. Consult uses an interactive WebView only in the menu. Close or pin returns to the existing game activity. On failure the player can retry or explicitly open the standalone site without passing cartridge data.

The in-memory reference is native text. Layout preferences are separate from saves, scoped to the player, cartridge and orientation. Large layouts can reserve a side or top region. Smaller layouts float the card. Lock removes pointer handlers. Unlock through the game menu. Hide, restore, reopen or unpin without closing the game. Check control clearance with each touch layout on device.

## Version 1

1. Open only the registered HTTPS root with embed=1, cartlink=1, gen and a fresh random UUID fragment. No native path, save, team state, memory, credential or player identifier is sent. Reject navigation, cleartext, arbitrary file and content access. Permit the first-party host, PokéAPI v2 and approved sprite paths. No HTTP redirects in resource retrieval. Bound requests to 8 MiB for the first-party origin, 2 MiB for data or images, 48 MiB per consult.
2. Transfer a single WebMessagePort to the exact top-level origin with the message `cartlink/1/<nonce>`. The page responds `ready/1/<nonce>`. Limit traffic to eight messages. No JavascriptInterface, arbitrary evaluation, native command channel or web-based permission decisions.
3. Accept one JSON object containing exactly v (integer 1), type (pin), nonce, title (1–64 characters) and body (1–320 characters). Limit UTF-8 to 2,048 bytes. Render text only. Invalid content never triggers a gameplay or storage operation. Close the port and destroy the interactive view on dismissal.
4. Reuse the PokeDeck catalogue and generation-aware type references. Pin selected text or the current Pokémon and matchups. Battle simulation stays outside reference mode. New companions require independent approval and scoped origins.

## Device release gate

Run on SM-S721B and a lower-memory Android target. Verify offline and renderer failure recovery, actual frame and audio pause, controller and touch release, same-process resume, portrait and landscape, rotation and safe insets. Record PSS and frame intervals before opening, during Consult, after pinning and after repeated teardown. A successful build or automated composable test cannot demonstrate those properties.
