package com.horridsf.recipie;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

public final class RecipiesPlugin extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private static final String MENU_TITLE = ChatColor.DARK_GREEN + "Shared Recipies";
    private static final String RECIPE_VIEW_TITLE = ChatColor.DARK_GREEN + "Recipe: ";
    private static final String CONFIRM_NAME = ChatColor.GREEN + "Confirm recipe";
    private static final int PAGE_SIZE = 45;
    private static final int[] RECIPE_VIEW_SLOTS = {10, 11, 12, 19, 20, 21, 28, 29, 30};

    private final Map<String, SharedRecipe> recipes = new LinkedHashMap<>();
    private final Map<UUID, Boolean> creating = new ConcurrentHashMap<>();
    private final Map<UUID, ItemStack[]> waitingForName = new ConcurrentHashMap<>();
    private File recipesFile;

    @Override
    public void onEnable() {
        recipesFile = new File(getDataFolder(), "recipes.yml");
        if (!loadRecipes()) {
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getServer().getPluginManager().registerEvents(this, this);
        var command = getCommand("recipies");
        if (command == null) {
            getLogger().severe("The recipies command is missing from plugin.yml.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        command.setExecutor(this);
        command.setTabCompleter(this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by a player.");
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("create")) {
            if (!player.hasPermission("recipies.create")) {
                player.sendMessage(ChatColor.RED + "You don't have permission to create recipes.");
            } else {
                beginCreation(player);
            }
        } else if (args.length >= 2 && args[0].equalsIgnoreCase("iconset")) {
            if (!player.hasPermission("recipies.create")) {
                player.sendMessage(ChatColor.RED + "You don't have permission to change recipe icons.");
            } else {
                setRecipeIcon(player, String.join(" ", args).substring(args[0].length() + 1));
            }
        } else if (args.length == 0) {
            openRecipeBook(player, 0);
        } else {
            player.sendMessage(ChatColor.YELLOW + "Use /recipies, /recipies create, or /recipies iconset <recipe>.");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("recipies.create")) {
            return List.of();
        }
        if (args.length == 1) {
            List<String> suggestions = new ArrayList<>();
            if ("create".startsWith(args[0].toLowerCase())) {
                suggestions.add("create");
            }
            if ("iconset".startsWith(args[0].toLowerCase())) {
                suggestions.add("iconset");
            }
            return suggestions;
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("iconset")) {
            String prefix = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)).toLowerCase();
            return recipes.values().stream()
                    .map(recipe -> ChatColor.stripColor(recipe.name()))
                    .filter(name -> name.toLowerCase().startsWith(prefix))
                    .toList();
        }
        return List.of();
    }

    private void setRecipeIcon(Player player, String requestedName) {
        ItemStack heldItem = player.getInventory().getItemInMainHand();
        if (heldItem.getType().isAir()) {
            player.sendMessage(ChatColor.RED + "Hold the item you want to use as the recipe icon.");
            return;
        }

        String plainName = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', requestedName)).trim();
        Map.Entry<String, SharedRecipe> matchingEntry = recipes.entrySet().stream()
                .filter(entry -> ChatColor.stripColor(entry.getValue().name()).equalsIgnoreCase(plainName))
                .findFirst()
                .orElse(null);
        if (matchingEntry == null) {
            player.sendMessage(ChatColor.RED + "Recipe not found: " + requestedName);
            return;
        }

        SharedRecipe updatedRecipe = matchingEntry.getValue().withIcon(heldItem);
        if (!saveRecipe(matchingEntry.getKey(), updatedRecipe)) {
            player.sendMessage(ChatColor.RED + "The recipe icon could not be saved. Check the server log and try again.");
            return;
        }
        recipes.put(matchingEntry.getKey(), updatedRecipe);
        player.sendMessage(ChatColor.GREEN + "Updated the icon for " + ChatColor.GOLD + updatedRecipe.name()
                + ChatColor.GREEN + ".");
    }

    private void beginCreation(Player player) {
        waitingForName.remove(player.getUniqueId());
        creating.put(player.getUniqueId(), true);
        InventoryView view = player.openWorkbench(player.getLocation(), true);
        if (view == null || !(view.getTopInventory() instanceof CraftingInventory inventory)) {
            creating.remove(player.getUniqueId());
            player.sendMessage(ChatColor.RED + "Could not open a crafting table.");
            return;
        }
        setConfirmButton(inventory);
        player.sendMessage(ChatColor.YELLOW + "Place the recipe ingredients in the crafting grid, then click the green dye to confirm.");
    }

    private void openRecipeBook(Player player, int page) {
        List<SharedRecipe> allRecipes = new ArrayList<>(recipes.values());
        int pageCount = Math.max(1, (allRecipes.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int currentPage = Math.max(0, Math.min(page, pageCount - 1));
        Inventory inventory = Bukkit.createInventory(null, 54, MENU_TITLE + ChatColor.GRAY + " (" + (currentPage + 1) + "/" + pageCount + ")");

        for (int i = 0; i < 45; i++) {
            inventory.setItem(i, namedItem(Material.GRAY_STAINED_GLASS_PANE, " ", List.of()));
        }

        int start = currentPage * PAGE_SIZE;
        int end = Math.min(start + PAGE_SIZE, allRecipes.size());
        for (int i = start; i < end; i++) {
            SharedRecipe recipe = allRecipes.get(i);
            inventory.setItem(i - start, recipeIcon(recipe));
        }

        if (currentPage > 0) {
            inventory.setItem(45, namedItem(Material.ARROW, ChatColor.YELLOW + "Previous page", List.of()));
        }
        if (player.hasPermission("recipies.create")) {
            inventory.setItem(49, namedItem(Material.CRAFTING_TABLE, ChatColor.GREEN + "Create a recipe", List.of(
                    ChatColor.GRAY + "Build it in the crafting grid."
            )));
        }
        if (currentPage + 1 < pageCount) {
            inventory.setItem(53, namedItem(Material.ARROW, ChatColor.YELLOW + "Next page", List.of()));
        }
        player.openInventory(inventory);
    }

    private void openRecipeView(Player player, SharedRecipe recipe, int returnPage) {
        RecipeViewHolder holder = new RecipeViewHolder(returnPage);
        Inventory inventory = Bukkit.createInventory(holder, 36, RECIPE_VIEW_TITLE + recipe.name());
        holder.setInventory(inventory);
        ItemStack filler = namedItem(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler);
        }

        ItemStack[] matrix = recipe.matrix();
        for (int i = 0; i < RECIPE_VIEW_SLOTS.length; i++) {
            ItemStack ingredient = matrix[i];
            inventory.setItem(RECIPE_VIEW_SLOTS[i], ingredient == null
                    ? namedItem(Material.LIGHT_GRAY_STAINED_GLASS_PANE, ChatColor.GRAY + "Empty", List.of())
                    : ingredient);
        }
        inventory.setItem(31, namedItem(Material.BOOK, ChatColor.YELLOW + "Back to recipe book", List.of()));
        player.openInventory(inventory);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (event.getView().getTopInventory().getHolder() instanceof RecipeViewHolder holder) {
            event.setCancelled(true);
            if (event.getRawSlot() == 31 && event.getClickedInventory() == event.getView().getTopInventory()) {
                openRecipeBook(player, holder.returnPage());
            }
            return;
        }

        if (event.getView().getTitle().startsWith(MENU_TITLE)) {
            event.setCancelled(true);
            if (event.getClickedInventory() != event.getView().getTopInventory()) {
                return;
            }
            int page = currentPage(event.getView().getTitle());
            int slot = event.getRawSlot();
            if (slot == 49) {
                if (player.hasPermission("recipies.create")) {
                    beginCreation(player);
                }
            } else if (slot == 45 && page > 0) {
                openRecipeBook(player, page - 1);
            } else if (slot == 53) {
                openRecipeBook(player, page + 1);
            } else if (slot >= 0 && slot < PAGE_SIZE) {
                int recipeIndex = page * PAGE_SIZE + slot;
                List<SharedRecipe> allRecipes = new ArrayList<>(recipes.values());
                if (recipeIndex < allRecipes.size()) {
                    openRecipeView(player, allRecipes.get(recipeIndex), page);
                }
            }
            return;
        }

        if (!creating.containsKey(player.getUniqueId())
                || !(event.getView().getTopInventory() instanceof CraftingInventory inventory)) {
            return;
        }

        if (event.getRawSlot() == 0) {
            event.setCancelled(true);
            ItemStack[] matrix = cloneMatrix(inventory.getMatrix());
            if (isEmpty(matrix)) {
                player.sendMessage(ChatColor.RED + "Put at least one ingredient in the grid first.");
                return;
            }
            creating.remove(player.getUniqueId());
            waitingForName.put(player.getUniqueId(), matrix);
            player.closeInventory();
            player.sendMessage(ChatColor.YELLOW + "Type the recipe name in chat, or type cancel.");
            return;
        }

        Bukkit.getScheduler().runTask(this, () -> {
            if (creating.containsKey(player.getUniqueId())
                    && player.getOpenInventory().getTopInventory() instanceof CraftingInventory openInventory) {
                setConfirmButton(openInventory);
            }
        });
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof RecipeViewHolder) {
            event.setCancelled(true);
            return;
        }

        if (!(event.getWhoClicked() instanceof Player player)
                || !creating.containsKey(player.getUniqueId())
                || !(event.getView().getTopInventory() instanceof CraftingInventory inventory)) {
            return;
        }
        if (event.getRawSlots().contains(0)) {
            event.setCancelled(true);
        } else {
            Bukkit.getScheduler().runTask(this, () -> {
                if (creating.containsKey(player.getUniqueId())
                        && player.getOpenInventory().getTopInventory() instanceof CraftingInventory openInventory) {
                    setConfirmButton(openInventory);
                }
            });
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (event.getInventory() instanceof CraftingInventory) {
            creating.remove(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        ItemStack[] matrix = waitingForName.remove(playerId);
        if (matrix == null) {
            return;
        }

        event.setCancelled(true);
        String name = event.getMessage().trim();
        Bukkit.getScheduler().runTask(this, () -> finishCreation(playerId, matrix, name));
    }

    private void finishCreation(UUID playerId, ItemStack[] matrix, String name) {
        Player player = Bukkit.getPlayer(playerId);
        if (player == null) {
            return;
        }
        if (name.equalsIgnoreCase("cancel")) {
            player.sendMessage(ChatColor.YELLOW + "Recipe creation cancelled.");
            return;
        }
        String formattedName = ChatColor.translateAlternateColorCodes('&', name);
        String plainName = ChatColor.stripColor(formattedName);
        if (plainName.isBlank() || plainName.length() > 48) {
            player.sendMessage(ChatColor.RED + "Recipe names must be between 1 and 48 characters. Start again with /recipies create.");
            return;
        }
        if (recipes.values().stream().anyMatch(recipe ->
                ChatColor.stripColor(recipe.name()).equalsIgnoreCase(plainName))) {
            waitingForName.put(playerId, matrix);
            player.sendMessage(ChatColor.RED + "That recipe name is already in use. Type a different name, or cancel.");
            return;
        }

        SharedRecipe recipe = new SharedRecipe(formattedName, matrix);
        String id = UUID.randomUUID().toString();
        if (!saveRecipe(id, recipe)) {
            player.sendMessage(ChatColor.RED + "The recipe could not be saved. Check the server log and try again.");
            return;
        }

        recipes.put(id, recipe);
        Bukkit.broadcastMessage(ChatColor.GREEN + "Recipe created: " + ChatColor.GOLD + formattedName
                + ChatColor.GREEN + " — use /recipies to see it!");
    }

    private void setConfirmButton(CraftingInventory inventory) {
        ItemStack button = namedItem(Material.GREEN_DYE, CONFIRM_NAME, List.of(
                ChatColor.GRAY + "Click to publish this recipe"
        ));
        inventory.setResult(button);
    }

    private boolean loadRecipes() {
        if (!recipesFile.exists()) {
            return true;
        }

        YamlConfiguration data = new YamlConfiguration();
        try {
            data.load(recipesFile);
        } catch (IOException | InvalidConfigurationException exception) {
            getLogger().log(Level.SEVERE, "Could not load recipes.yml.", exception);
            return false;
        }

        ConfigurationSection section = data.getConfigurationSection("recipes");
        if (section == null) {
            return true;
        }
        for (String id : section.getKeys(false)) {
            ConfigurationSection recipeSection = section.getConfigurationSection(id);
            if (recipeSection == null || !recipeSection.isString("name")) {
                getLogger().warning("Skipping invalid recipe entry " + id + " in recipes.yml.");
                continue;
            }
            ItemStack[] matrix = new ItemStack[9];
            ConfigurationSection ingredients = recipeSection.getConfigurationSection("ingredients");
            if (ingredients != null) {
                for (String slotText : ingredients.getKeys(false)) {
                    int slot;
                    try {
                        slot = Integer.parseInt(slotText);
                    } catch (NumberFormatException exception) {
                        getLogger().warning("Skipping invalid ingredient slot in recipe " + id + ".");
                        continue;
                    }
                    ConfigurationSection ingredient = ingredients.getConfigurationSection(slotText);
                    if (slot < 0 || slot >= matrix.length || ingredient == null) {
                        getLogger().warning("Skipping invalid ingredient in recipe " + id + ".");
                        continue;
                    }
                    Material material = Material.matchMaterial(ingredient.getString("material", ""));
                    int amount = ingredient.getInt("amount", 0);
                    if (material == null || !material.isItem() || amount < 1 || amount > material.getMaxStackSize()) {
                        getLogger().warning("Skipping invalid ingredient in recipe " + id + ".");
                        continue;
                    }
                    matrix[slot] = new ItemStack(material, amount);
                }
            }
            if (isEmpty(matrix)) {
                getLogger().warning("Skipping recipe " + id + " because it has no valid ingredients.");
                continue;
            }
            ItemStack icon = recipeSection.getItemStack("icon");
            recipes.put(id, new SharedRecipe(recipeSection.getString("name"), matrix, icon));
        }
        return true;
    }

    private boolean saveRecipe(String id, SharedRecipe recipe) {
        YamlConfiguration data = new YamlConfiguration();
        for (Map.Entry<String, SharedRecipe> entry : recipes.entrySet()) {
            writeRecipe(data, entry.getKey(), entry.getValue());
        }
        writeRecipe(data, id, recipe);

        try {
            if (!getDataFolder().exists() && !getDataFolder().mkdirs()) {
                getLogger().severe("Could not create the plugin data folder.");
                return false;
            }
            data.save(recipesFile);
            return true;
        } catch (IOException exception) {
            getLogger().log(Level.SEVERE, "Could not save recipes.yml.", exception);
            return false;
        }
    }

    private void writeRecipe(YamlConfiguration data, String id, SharedRecipe recipe) {
        String path = "recipes." + id;
        data.set(path + ".name", recipe.name());
        data.set(path + ".icon", recipe.icon());
        ItemStack[] matrix = recipe.matrix();
        for (int slot = 0; slot < matrix.length; slot++) {
            ItemStack ingredient = matrix[slot];
            if (ingredient != null && !ingredient.getType().isAir()) {
                data.set(path + ".ingredients." + slot + ".material", ingredient.getType().name());
                data.set(path + ".ingredients." + slot + ".amount", ingredient.getAmount());
            }
        }
    }

    private static ItemStack namedItem(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack recipeIcon(SharedRecipe recipe) {
        ItemStack icon = recipe.icon();
        if (icon == null || icon.getType().isAir()) {
            icon = new ItemStack(Material.PAPER);
        }
        ItemMeta meta = icon.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + recipe.name());
        meta.setLore(recipe.ingredientLore());
        icon.setItemMeta(meta);
        return icon;
    }

    private static ItemStack[] cloneMatrix(ItemStack[] matrix) {
        ItemStack[] copy = new ItemStack[matrix.length];
        for (int i = 0; i < matrix.length; i++) {
            copy[i] = matrix[i] == null ? null : matrix[i].clone();
        }
        return copy;
    }

    private static boolean isEmpty(ItemStack[] matrix) {
        for (ItemStack item : matrix) {
            if (item != null && !item.getType().isAir()) {
                return false;
            }
        }
        return true;
    }

    private static int currentPage(String title) {
        int open = title.lastIndexOf('(');
        int slash = title.indexOf('/', open);
        if (open < 0 || slash < 0) {
            return 0;
        }
        try {
            return Math.max(0, Integer.parseInt(title.substring(open + 1, slash)) - 1);
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    private record SharedRecipe(String name, ItemStack[] matrix, ItemStack icon) {
        private SharedRecipe {
            matrix = cloneMatrix(matrix);
            icon = icon == null ? null : icon.clone();
        }

        private SharedRecipe(String name, ItemStack[] matrix) {
            this(name, matrix, null);
        }

        @Override
        public ItemStack[] matrix() {
            return cloneMatrix(matrix);
        }

        @Override
        public ItemStack icon() {
            return icon == null ? null : icon.clone();
        }

        private SharedRecipe withIcon(ItemStack newIcon) {
            return new SharedRecipe(name, matrix, newIcon);
        }

        private List<String> ingredientLore() {
            List<String> lore = new ArrayList<>();
            for (int slot = 0; slot < matrix.length; slot++) {
                ItemStack ingredient = matrix[slot];
                if (ingredient != null && !ingredient.getType().isAir()) {
                    lore.add(ChatColor.GRAY + "Slot " + (slot + 1) + ": " + ingredient.getAmount()
                            + " x " + ingredient.getType().name().toLowerCase().replace('_', ' '));
                }
            }
            lore.add(ChatColor.DARK_GRAY + "Created by a player");
            return lore;
        }
    }

    private static final class RecipeViewHolder implements InventoryHolder {
        private final int returnPage;
        private Inventory inventory;

        private RecipeViewHolder(int returnPage) {
            this.returnPage = returnPage;
        }

        private int returnPage() {
            return returnPage;
        }

        private void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
