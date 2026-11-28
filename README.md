# Recipie-plugin

A Paper plugin that lets players publish recipes to a shared in-game recipe book.

## Commands

- `/recipies` opens the shared recipe book.
- Click a recipe in the book to view its ingredient layout in a read-only crafting-grid menu. Items cannot be moved or taken from this menu. Use the book button to return to the same page.
- `/recipies create` opens a crafting table. Place ingredients in its 3x3 grid, click the green dye to confirm, then type a name in chat. The recipe is saved for the whole server and announced to everyone.
- Hold the item you want to use, then run `/recipies iconset <recipe>` to set that recipe's icon in the book. Recipe names with spaces are supported.
- Recipe names support Minecraft formatting codes using `&` (for example, `&6Golden Apple` displays in gold). Formatting codes do not count toward the 48-character visible-name limit.
- Type `cancel` when prompted for a name to stop without publishing.

Recipes are stored in `plugins/RecipiePlugin/recipes.yml` and remain available after server restarts. The recipe book lists each recipe's ingredients and grid positions.

The `recipies.use` permission (default: everyone) allows players to browse the recipe book. The separate `recipies.create` permission (default: operators) is required to create recipes and change their icons. Grant it with `/lp group <group> permission set recipies.create true` when using LuckPerms.

## Build

Build with Java 21 or newer and Maven using `mvn package`. Copy `target/recipie-plugin-1.0.0.jar` into the Paper server's `plugins` folder. This project compiles against the Paper 1.21.4 API; test against the specific Paper release you plan to run.