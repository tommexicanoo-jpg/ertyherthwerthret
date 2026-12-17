package com.arenapvp;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Victorias y bajas de cada jugador, guardadas en el mundo para el ranking del lobby. */
public class Estadisticas {
    public static class Reg {
        public String nombre = "?";
        public int victorias, bajas;
    }

    private final Map<UUID, Reg> datos = new HashMap<>();
    private final MinecraftServer server;

    public Estadisticas(MinecraftServer server) {
        this.server = server;
        try {
            Path f = Respaldo.carpeta(server).resolve("stats.dat");
            if (Files.exists(f)) {
                NbtCompound n = NbtIo.readCompressed(f, NbtSizeTracker.ofUnlimitedBytes());
                for (String k : n.getKeys()) {
                    NbtCompound c = n.getCompound(k);
                    Reg r = new Reg();
                    r.nombre = c.getString("n");
                    r.victorias = c.getInt("v");
                    r.bajas = c.getInt("b");
                    datos.put(UUID.fromString(k), r);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public Reg de(ServerPlayerEntity p) {
        Reg r = datos.computeIfAbsent(p.getUuid(), u -> new Reg());
        r.nombre = p.getName().getString();
        return r;
    }

    public void guardar() {
        try {
            NbtCompound n = new NbtCompound();
            for (Map.Entry<UUID, Reg> e : datos.entrySet()) {
                NbtCompound c = new NbtCompound();
                c.putString("n", e.getValue().nombre);
                c.putInt("v", e.getValue().victorias);
                c.putInt("b", e.getValue().bajas);
                n.put(e.getKey().toString(), c);
            }
            NbtIo.writeCompressed(n, Respaldo.carpeta(server).resolve("stats.dat"));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /** Los mejores de siempre (aunque no estén conectados). */
    public List<Reg> top(int n) {
        List<Reg> l = new ArrayList<>(datos.values());
        l.removeIf(r -> r.victorias == 0 && r.bajas == 0);
        l.sort(Comparator.<Reg>comparingInt(r -> r.victorias).thenComparingInt(r -> r.bajas).reversed());
        return l.size() > n ? new ArrayList<>(l.subList(0, n)) : l;
    }

    /** Ordena de mejor a peor: victorias y luego bajas. */
    public List<ServerPlayerEntity> ordenar(List<ServerPlayerEntity> lista) {
        List<ServerPlayerEntity> l = new ArrayList<>(lista);
        l.sort(Comparator.<ServerPlayerEntity>comparingInt(p -> de(p).victorias)
                .thenComparingInt(p -> de(p).bajas).reversed());
        return l;
    }
}
