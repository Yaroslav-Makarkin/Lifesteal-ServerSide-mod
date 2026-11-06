# API notes (verified in the project sources or by a successful build)

Read this file before using any Minecraft or Fabric API. After you verify a new signature in the sources, append one line here. Never write a line you did not verify.

Sources: C:/Users/jaros/Desktop/LifeSteal/.gradle/loom-cache/minecraftMaven/net/minecraft/minecraft-clientOnly-7e9a32a5b8/26.3/minecraft-clientOnly-7e9a32a5b8-26.3-sources.jar

- AbstractContainerMenu.setItem(int slotIndex, int stateId, ItemStack) - the second argument is the stateId, NOT a slot. To clear the anvil result use getSlot(2).set(ItemStack.EMPTY).
- net.minecraft.world.MenuProvider - this is the package in 26.3 (not world.inventory).
- ServerPlayer.drop(ItemStack, boolean, net.minecraft.util.Prediction) - compiles in LifeSteal.java.
- net.minecraft.ChatFormatting (Minecraft 26.3) - enum constants RED, GREEN, YELLOW, GRAY, WHITE, GOLD and LIGHT_PURPLE are declared in ChatFormatting.java in the common sources jar.
Sources-common (server classes like ServerPlayer and AbstractContainerMenu are HERE, not in the clientOnly jar): C:/Users/jaros/Desktop/LifeSteal/.gradle/loom-cache/minecraftMaven/net/minecraft/minecraft-common-7e9a32a5b8/26.3/minecraft-common-7e9a32a5b8-26.3-sources.jar
