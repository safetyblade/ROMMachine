# CARTLINK Plugin 2 and pull-context contract (CL-FD-01)

Approved candidate: FIGHTDEX, origin https://fightdex.vercel.app/, reference entry /cartlink-reference.html. Explicit per-cartridge opt-in; no JUNIOR release. Existing PokeDeck and v1/v2 pins preserved. Reference phase uses native interactive combo cards (manual Next/Previous/Reset), not automatic input recognition.

## Context v2 extension
On the existing nonce-bound WebMessagePort, trusted built-in providers may request one topic:
`{"v":2,"type":"context-request","nonce":"<session>","requestId":1,"topic":"game"}`.
Response: same v/nonce/requestId/topic, type context-response, data object. Request <=2048 bytes, existing session message quota. Other providers receive no privileged context.

| Topic | Available now | Future adapter |
|---|---|---|
| capabilities | available topic flags, provenance | versioned per-runtime capabilities |
| game | canonical matched edition ID, system ID, Pokémon generation/ruleset and inferred/manual source | verified revision and ROM-hack adapter ID |
| selection | unavailable | explicit selected fighter, party member or encounter identifier, verified provenance |
| runtime | unavailable | opt-in decoded party, battle/opponent, HP/status, moves/PP, location, fighter/stance; edition-specific validated adapter only |
| input | unavailable | read-only normalized player action, direction, press/release, monotonic time and mapping; native trainer |
No raw ROM filename/path, save bytes, memory dumps, profile IDs, credentials, write commands or emulator injection. Unknown is null or available:false, never invented defaults. Do not infer live Pokémon from pinned references. ROM hacks require separately verified decoder support. Host remains authoritative for permissions and lifecycle; native dock should stay lightweight. A native card is manual until controller observation/recognition is implemented and tested. WebViews are not kept alive during play.

## Next gates
Deploy provider entry; validate handshake and search, native combo card and exact-edition selection, PokeDeck context fallback and manual selection. Add bounded runtime adapters per exact title/revision and native event observation after security/performance review. Test against actual cartridge with an unknown hack and one known vanilla title; measure PSS/frame timing. Preserve PokeDeck and other providers. No release claim before CI and device acceptance.
