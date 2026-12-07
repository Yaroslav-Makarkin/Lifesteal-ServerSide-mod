package com.jarda.lifesteal.menu;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

import java.util.function.Consumer;

/**
 * Základní třída pro zamčené GUI ve stylu truhly, která ignoruje všechny typy kliknutí
 * kromě povolených obslužných funkcí na konkrétních slotech.
 * Zamyká i sloty hráče (inventář, panel rychlého výběru a druhou ruku).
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
            int row = i / 9;
            int column = i % 9;
            this.addSlot(new LockedSlot(this.container, i, containerSlotX(column), containerSlotY(row)));
        }

        // Přidáme sloty inventáře hráče (zamčené)
        // Hlavní inventář: 3 řádky x 9 = 27 slotů (indexy 9-35 v inventáři hráče)
        // Panel rychlého výběru: 9 slotů (indexy 0-8 v inventáři hráče)
        Inventory playerInv = player.getInventory();
        
        // Hlavní inventář (3 řádky)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                int playerInvIndex = 9 + row * 9 + col; // 9-35
                this.addSlot(new LockedPlayerSlot(playerInv, playerInvIndex, containerSlotX(col), playerInventoryY(rows, row)));
            }
        }
        
        // Panel rychlého výběru
        for (int col = 0; col < 9; col++) {
            int playerInvIndex = col; // 0-8
            this.addSlot(new LockedPlayerSlot(playerInv, playerInvIndex, containerSlotX(col), hotbarY(rows)));
        }
        
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    static int containerSlotX(int column) {
        return 8 + column * 18;
    }

    static int containerSlotY(int row) {
        return 18 + row * 18;
    }

    static int playerInventoryY(int rows, int row) {
        return rows * 18 + 31 + row * 18;
    }

    static int hotbarY(int rows) {
        return rows * 18 + 89;
    }

    @Override
    public void clicked(int slotIndex, int buttonNum, ContainerInput containerInput, Player player) {
        // Povolíme levý klik (PICKUP, tlačítko 0) na slotech s obslužnou funkcí v GUI.
        // Ostatní interakce i kliknutí do inventáře hráče zablokujeme.
        
        int containerSize = this.container.getContainerSize();
        
        // Povolíme pouze levý klik na slotech GUI s obslužnou funkcí.
        if (clickCallback != null 
                && slotIndex >= 0 
                && slotIndex < containerSize 
                && containerInput == ContainerInput.PICKUP 
                && buttonNum == 0) {
            
            // Vytvoříme kontext kliknutí pro obslužnou funkci.
            ClickContext context = new ClickContext(slotIndex, net.minecraft.world.inventory.ClickAction.PRIMARY, this);
            clickCallback.accept(context);
            
            // Znovu synchronizujeme stav s klientem.
            this.refreshAll();
            return;
        }
        
        // Ostatní kliknutí zablokujeme tím, že nezavoláme super.clicked().
        // Tím zamezíme přesunu klávesou Shift, přetažení, výměně číselnou klávesou i vyhození.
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
        this.broadcastFullState();
    }

    public boolean clickMenu(ServerPlayer player, int slotId, int button, net.minecraft.world.inventory.ClickAction action) {
        // Ignorujeme všechny typy kliknutí.
        if (slotId < 0) {
            return false;
        }
        
        // Ověříme, zda má tento slot obslužnou funkci; sloty inventáře hráče ji nemají.
        int containerSize = this.container.getContainerSize();
        if (clickCallback != null && slotId < containerSize) {
            ClickContext context = new ClickContext(slotId, action, this);
            clickCallback.accept(context);
        }
        
        // Znovu synchronizujeme stav s klientem, aby se předměty nezobrazily na špatných místech.
        this.refreshAll();
        return true;
    }

    /**
     * Kontext kliknutí pro obslužnou funkci.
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

    private static class LockedSlot extends Slot {
        LockedSlot(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }
    }

    private static class LockedPlayerSlot extends Slot {
        LockedPlayerSlot(Inventory inventory, int index, int x, int y) {
            super(inventory, index, x, y);
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }
    }
}
