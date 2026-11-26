# Champions AI V39

V39 integrates the existing V31 six-to-three selection evaluator and V32 lead/opening planner. For each candidate trio, it evaluates lead candidates, opening-action heuristics, role coverage, and a textual win-condition concept, then ranks up to ten plans.

Input one Pokémon per line: `Name|Type1/Type2|RoleTags`. Types and roles are Japanese labels as used by the app. Example: `ガブリアス|ドラゴン/じめん|先発/物理/崩し`.

This is a heuristic planning aid, not a battle simulator or win-rate predictor. It does not fully model moves, abilities, items, stats, damage, or opponent decisions. Missing opposing Pokémon are not evaluated.

Build with Android Studio or the GitHub Actions workflow `Build Champions AI V39 APK`.
