package com.voltic.lobby.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

/**
 * Custom InventoryHolder to identify the Per-World Inventories Manager GUI safely.
 */
public class InventoryManagementGuiHolder implements InventoryHolder {

    private Inventory inventory;

    public void setInventory(@NotNull Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    @NotNull
    public Inventory getInventory() {
        return this.inventory;
    }
}
