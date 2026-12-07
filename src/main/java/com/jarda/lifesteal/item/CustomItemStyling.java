package com.jarda.lifesteal.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/**
 * Vanilla item names and lore render italic by default; every custom item must opt out.
 */
public final class CustomItemStyling {
    private CustomItemStyling() {
    }

    public static Component name(String text, ChatFormatting color) {
        return Component.literal(text).withStyle(Style.EMPTY.withColor(color).withItalic(false));
    }

    public static Component lore(String text) {
        return Component.literal(text).withStyle(Style.EMPTY.withColor(ChatFormatting.GRAY).withItalic(false));
    }

    /** Removes italics from an already built component, keeping its color and decorations. */
    public static Component plain(Component component) {
        if (component == null) {
            return null;
        }
        return component.copy().withStyle(component.getStyle().withItalic(false));
    }
}