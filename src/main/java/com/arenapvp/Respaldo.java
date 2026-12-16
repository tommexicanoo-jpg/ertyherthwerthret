package com.arenapvp;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import net.minecraft.world.GameMode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Guarda en disco inventario y posición antes de pelear, para que nadie pierda nada. */
public class Respaldo {
    public static Path carpeta(MinecraftServer server) throws IOException {
        Path p = server.getSavePath(WorldSavePath.ROOT).resolve("arenapvp");
        Files.createDirectories(p);
        return p;
    }

    public static boolean guardar(ServerPlayerEntity p) {
        try {
            Path archivo = carpeta(p.getServer()).resolve(p.getUuidAsString() + ".dat");
            if (Files.exists(archivo)) return true; // no pisar un respaldo pendiente
            NbtCompound n = new NbtCompound();
            n.put("inventario", p.getInventory().writeNbt(new net.minecraft.nbt.NbtList()));
            n.putString("mundo", p.getServerWorld().getRegistryKey().getValue().toString());
            n.putDouble("x", p.getX());
            n.putDouble("y", p.getY());
            n.putDouble("z", p.getZ());
            n.putString("modo", p.interactionManager.getGameMode().getName());
            n.putFloat("vida", p.getHealth());
            n.putInt("hambre", p.getHungerManager().getFoodLevel());
            NbtIo.writeCompressed(n, archivo);
            return true;
        } catch (IOException e) {
            e.printStackTrace();
            return false;
        }
    }

    public static void restaurar(ServerPlayerEntity p) {
        try {
            Path archivo = carpeta(p.getServer()).resolve(p.getUuidAsString() + ".dat");
            if (!Files.exists(archivo)) return;
            NbtCompound n = NbtIo.readCompressed(archivo, NbtSizeTracker.ofUnlimitedBytes());
            ServerWorld mundo = p.getServer().getWorld(RegistryKey.of(RegistryKeys.WORLD, Identifier.of(n.getString("mundo"))));
            if (mundo == null) mundo = p.getServer().getOverworld();
            p.clearStatusEffects();
            p.extinguish();
            p.fallDistance = 0;
            p.changeGameMode(GameMode.byName(n.getString("modo"), GameMode.SURVIVAL));
            p.teleport(mundo, n.getDouble("x"), n.getDouble("y"), n.getDouble("z"), p.getYaw(), p.getPitch());
            p.getInventory().clear();
            p.getInventory().readNbt(n.getList("inventario", NbtElement.COMPOUND_TYPE));
            p.setHealth(n.getFloat("vida"));
            p.getHungerManager().setFoodLevel(n.getInt("hambre"));
            p.currentScreenHandler.sendContentUpdates();
            Files.delete(archivo);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
