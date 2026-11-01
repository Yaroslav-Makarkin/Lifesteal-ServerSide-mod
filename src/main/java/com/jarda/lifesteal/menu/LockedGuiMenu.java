package com.jarda.lifesteal.menu;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

import java.util.function.Consumer;

/**
 * Základní třída pro zamčené GUI (chest-style), které ignoruje všechny typy kliknutí
 * kromě povolených callbacků na konkrétních slotech.
 * Zamyká i sloty hráče (inventář, hotbar, offhand).
 */
public abstract class LockedGuiMenu extends AbstractContainerMenu {
    private final ServerPlayer player;
    private final SimpleContainer container;
    protected Consumer<ClickContext> clickCallback;

    protected LockedGuiMenu(MenuType<?> type, int containerId, ServerPlayer player, int rows, Consumer<ClickContext> clickCallback) {
        super(type, containerId);
        this.player = player;
        this.container = new SimpleContainer(rows * 9);
        this.clickCallback = clickCallback;
        
        int containerSize = rows * 9;

        // Přidáme sloty kontejneru (GUI)
        for (int i = 0; i < containerSize; i++) {
            final int slotIndex = i;
            this.addSlot(new LockedSlot(this.container, i, 0, 0) {
                public boolean mayPickup(ServerPlayer player) {
                    return false;
                }
                
                public boolean mayPlace(ItemStack stack) {
                    return false;
                }
            });
        }

        // Přidáme sloty inventáře hráče (zamčené)
        // Hlavní inventář: 3 řádky x 9 = 27 slotů (indexy 9-35 v player inventory)
        // Hotbar: 9 slotů (indexy 0-8 v player inventory)
        // Offhand: 1 slot (index 40 v player inventory)
        Inventory playerInv = player.getInventory();
        
        // Hlavní inventář (3 řádky)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                int playerInvIndex = 9 + row * 9 + col; // 9-35
                int slotIndex = containerSize + row * 9 + col;
                this.addSlot(new LockedPlayerSlot(playerInv, playerInvIndex, 0, 0));
            }
        }
        
        // Hotbar
        for (int col = 0; col < 9; col++) {
            int playerInvIndex = col; // 0-8
            int slotIndex = containerSize + 27 + col;
            this.addSlot(new LockedPlayerSlot(playerInv, playerInvIndex, 0, 0));
        }
        
        // Offhand
        this.addSlot(new LockedPlayerSlot(playerInv, 40, 0, 0));
    }

    public boolean stillValid(ServerPlayer player) {
        return true;
    }

    public ItemStack quickMoveStack(ServerPlayer player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public void clicked(int slotIndex, int buttonNum, ContainerInput containerInput, Player player) {
        // Allow left-click (PICKUP, button 0) on button slots (slots with callback) in the GUI container
        // Block all other interactions (shift-click, drag, number keys, Q, double-click, right-click, etc.)
        // Also block all interactions in player inventory slots
        
        int containerSize = this.container.getContainerSize();
        
        // Only allow left-click on GUI slots that have a callback
        if (clickCallback != null 
                && slotIndex >= 0 
                && slotIndex < containerSize 
                && containerInput == ContainerInput.PICKUP 
                && buttonNum == 0) {
            
            // Create a synthetic ClickContext for the callback
            ClickContext context = new ClickContext(slotIndex, net.minecraft.world.inventory.ClickAction.PRIMARY, this);
            clickCallback.accept(context);
            
            // Resync client to prevent visual desync
            this.refreshAll();
            return;
        }
        
        // Block all other clicks by not calling super.clicked()
        // This prevents: shift-click, drag, number key swap, Q drop, double-click, right-click, etc.
    }

    /**
     * Nastaví item na daný slot a posílá aktualizaci klientovi.
     */
    public void setItem(int slot, ItemStack stack) {
        this.container.setItem(slot, stack);
        this.broadcastChanges();
    }

    /**
     * Aktualizuje jen jeden slot u klienta.
     */
    public void refreshSlot(int slot) {
        ItemStack stack = this.container.getItem(slot);
        player.connection.send(new ClientboundContainerSetSlotPacket(this.containerId, this.incrementStateId(), slot, stack));
    }

    /**
     * Posílá celý obsah kontejneru klientovi.
     */
    public void refreshAll() {
        net.minecraft.core.NonNullList<ItemStack> items = net.minecraft.core.NonNullList.withSize(this.container.getContainerSize(), ItemStack.EMPTY);
        for (int i = 0; i < this.container.getContainerSize(); i++) {
            items.set(i, this.container.getItem(i));
        }
        player.connection.send(new ClientboundContainerSetContentPacket(this.containerId, this.incrementStateId(), items, ItemStack.EMPTY));
    }

    public boolean clickMenu(ServerPlayer player, int slotId, int button, net.minecraft.world.inventory.ClickAction action) {
        // Ignorujeme všechny typy kliknutí
        if (slotId < 0) {
            return false;
        }
        
        // Zkontrolujeme, zda máme callback pro tento slot (pouze pro GUI sloty, ne player inventory)
        int containerSize = this.container.getContainerSize();
        if (clickCallback != null && slotId < containerSize) {
            ClickContext context = new ClickContext(slotId, action, this);
            clickCallback.accept(context);
        }
        
        // Resync klienta aby nic neviděl jako posunuté
        this.refreshAll();
        return true;
    }

    /**
     * Kontext kliknutí pro callback.
     */
    public static class ClickContext {
        private final int slot;
        private final net.minecraft.world.inventory.ClickAction action;
        private final LockedGuiMenu menu;

        public ClickContext(int slot, net.minecraft.world.inventory.ClickAction action, LockedGuiMenu menu) {
            this.slot = slot;
            this.action = action;
            this.menu = menu;
        }

        public int getSlot() { return slot; }
        public net.minecraft.world.inventory.ClickAction getAction() { return action; }
        public LockedGuiMenu getMenu() { return menu; }
        
        public boolean isLeftClick() { return net.minecraft.world.inventory.ClickAction.PRIMARY == action; }
        public boolean isRightClick() { return net.minecraft.world.inventory.ClickAction.SECONDARY == action; }
        public boolean isShiftClick() { return false; } // QUICK_MOVE is handled separately and blocked
    }

    /**
     * Slot kontejneru, který nelze manipulovat.
     */
    private static class LockedSlot extends Slot {
        public LockedSlot(net.minecraft.world.Container container, int index, int x, int y) {
            super(container, index, x, y);
        }
        
        public boolean mayPickup(ServerPlayer player) {
            return false;
        }
        
        public boolean mayPlace(net.minecraft.world.item.ItemStack stack) {
            return false;
        }
    }

    /**
     * Slot inventáře hráče, který nelze manipulovat.
     */
    private static class LockedPlayerSlot extends Slot {
        public LockedPlayerSlot(Inventory inventory, int index, int x, int y) {
            super(inventory, index, x, y);
        }
        
        public boolean mayPickup(ServerPlayer player) {
            return false;
        }
        
        public boolean mayPlace(net.minecraft.world.item.ItemStack stack) {
            return false;
        }
    }
}