To load a traditional Anvil world with CSWM, convert it to the Slime Region Format (SRF) using the built-in in-game/console import command:

## Using the `/swm importworld` command
1. Place your world folder inside your server's root directory (or note its path relative to the server directory).
2. Make sure the world is unloaded. Loaded worlds cannot be imported.
3. Run `/swm importworld <path-to-world> <data-source> [new-world-name]` (alias: `/swm import`).
   - If you omit `[new-world-name]`, the world will be saved using the folder's name.
   - Nested sub-folder names are supported (for example, `bedwars/solo/map1` or `skywars/teams/ranked/map2`). Parent directories are created automatically when using the `file` data source.
4. Run the exact same command a second time to confirm the import.
5. Done! The world is now stored in the specified data source. Remember to add it to `worlds.yml` before loading it with `/swm load`.

> **Note:** There is no separate standalone converter jar — all world conversion is handled directly by `/swm importworld` (or programmatically via `SlimePlugin#importWorld`).