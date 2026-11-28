# Recipie-plugin

A Paper plugin that lets players publish recipes to a shared in-game recipe book.

## Commands

- `/recipies` opens the shared recipe book.
- `/recipies create` opens a crafting table. Place ingredients in its 3x3 grid, click the green dye to confirm, then type a name in chat. The recipe is saved for the whole server and announced to everyone.
- Type `cancel` when prompted for a name to stop without publishing.

Recipes are stored in `plugins/RecipiePlugin/recipes.yml` and remain available after server restarts. The recipe book lists each recipe's ingredients and grid positions.

## Build

Build with Java 21 or newer and Maven using `mvn package`. Copy `target/recipie-plugin-1.0.0.jar` into the Paper server's `plugins` folder. This project compiles against the Paper 1.21.4 API; test against the specific Paper release you plan to run.