package com.arenapvp;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LadderBlock;
import net.minecraft.block.LeavesBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Calcula el plano completo de la arena. La misma semilla y radio dan la misma arena. */
public class Arena {
    public static final int SUELO = 64;

    private record Tema(String nombre, Block arriba, Block abajo, Block roca, Block muro, Block tablas,
                        Block tronco, Block hojas, Block camino) {}

    private static final Tema[] TEMAS = {
            new Tema("Pradera Salvaje", Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.STONE, Blocks.STONE_BRICKS,
                    Blocks.OAK_PLANKS, Blocks.OAK_LOG, Blocks.OAK_LEAVES, Blocks.DIRT_PATH),
            new Tema("Desierto Maldito", Blocks.SAND, Blocks.SANDSTONE, Blocks.SANDSTONE, Blocks.CUT_SANDSTONE,
                    Blocks.ACACIA_PLANKS, Blocks.ACACIA_LOG, Blocks.ACACIA_LEAVES, Blocks.SMOOTH_SANDSTONE),
            new Tema("Cumbres Heladas", Blocks.SNOW_BLOCK, Blocks.DIRT, Blocks.PACKED_ICE, Blocks.DEEPSLATE_BRICKS,
                    Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES, Blocks.GRAVEL),
            new Tema("Bosque Carmesí", Blocks.CRIMSON_NYLIUM, Blocks.NETHERRACK, Blocks.BLACKSTONE,
                    Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CRIMSON_PLANKS, Blocks.CRIMSON_STEM,
                    Blocks.NETHER_WART_BLOCK, Blocks.SOUL_SOIL)
    };

    public final int radio;
    public final long semilla;
    public final String nombre;
    public final Map<BlockPos, BlockState> bloques = new LinkedHashMap<>();
    public final List<BlockPos> cofres = new ArrayList<>();
    public final List<BlockPos> cofresCentro = new ArrayList<>();

    private final Tema tema;
    private final Random azar;
    private final double fase1, fase2;
    private final List<int[]> planos = new ArrayList<>(); // x, z, radio plano

    public Arena(int radio, long semilla) {
        this.radio = radio;
        this.semilla = semilla;
        this.azar = new Random(semilla);
        this.tema = TEMAS[azar.nextInt(TEMAS.length)];
        this.nombre = tema.nombre();
        this.fase1 = azar.nextDouble() * 10;
        this.fase2 = azar.nextDouble() * 10;

        planos.add(new int[]{0, 0, 13});
        double giro = azar.nextDouble() * Math.PI;
        for (int i = 0; i < 8; i++) {
            double a = giro + i * Math.PI / 4;
            planos.add(new int[]{(int) (Math.cos(a) * radio * 0.58), (int) (Math.sin(a) * radio * 0.58), 7});
        }

        terreno();
        for (int i = 1; i < planos.size(); i++) camino(planos.get(i)[0], planos.get(i)[1]);
        coliseo();
        int inicio = azar.nextInt(6);
        for (int i = 1; i < planos.size(); i++) {
            int x = planos.get(i)[0], z = planos.get(i)[1];
            switch ((inicio + i) % 6) {
                case 0 -> torre(x, z);
                case 1 -> casa(x, z);
                case 2 -> ruinas(x, z);
                case 3 -> piramide(x, z);
                case 4 -> campamento(x, z);
                default -> puente(x, z);
            }
        }
        decoracion();
        muralla();
    }

    public int altura(int x, int z) {
        double h = 2.5 * Math.sin(x / 9.0 + fase1) * Math.cos(z / 11.0 + fase2) + 1.5 * Math.sin((x + z) / 6.0 + fase2);
        double factor = 1;
        for (int[] p : planos) {
            double d = Math.hypot(x - p[0], z - p[1]);
            factor = Math.min(factor, Math.max(0, Math.min(1, (d - p[2]) / 6.0)));
        }
        return SUELO + (int) Math.round(h * factor);
    }

    private void poner(int x, int y, int z, Block b) {
        bloques.put(new BlockPos(x, y, z), b.getDefaultState());
    }

    private void cofre(int x, int y, int z, boolean centro) {
        poner(x, y, z, Blocks.CHEST);
        (centro ? cofresCentro : cofres).add(new BlockPos(x, y, z));
    }

    private void terreno() {
        for (int x = -radio; x <= radio; x++) {
            for (int z = -radio; z <= radio; z++) {
                double d = Math.hypot(x, z);
                if (d > radio) continue;
                int h = altura(x, z);
                int fondo = SUELO - 3 - (int) ((1 - d / radio) * 6) - azar.nextInt(2);
                for (int y = fondo; y <= h; y++) {
                    poner(x, y, z, y == h ? tema.arriba() : y > h - 3 ? tema.abajo() : tema.roca());
                }
            }
        }
    }

    private void camino(int tx, int tz) {
        int pasos = (int) Math.hypot(tx, tz);
        for (int i = 0; i <= pasos; i++) {
            int x = tx * i / pasos, z = tz * i / pasos;
            for (int dx = 0; dx < 2; dx++)
                for (int dz = 0; dz < 2; dz++)
                    poner(x + dx, altura(x + dx, z + dz), z + dz, tema.camino());
        }
    }

    private void coliseo() {
        int y = SUELO;
        for (int x = -11; x <= 11; x++) {
            for (int z = -11; z <= 11; z++) {
                double d = Math.hypot(x, z);
                if (d > 11) continue;
                poner(x, y, z, d > 9 ? Blocks.CHISELED_STONE_BRICKS : tema.muro());
                // Anillo con cuatro entradas
                if (d > 9.5 && Math.abs(x) > 2 && Math.abs(z) > 2) {
                    int alto = ((x + z) & 1) == 0 ? 4 : 3;
                    for (int h = 1; h <= alto; h++) poner(x, y + h, z, tema.muro());
                }
            }
        }
        // Plataforma central elevada con escalera
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++)
                poner(x, y + 7, z, tema.tablas());
        for (int h = 1; h <= 7; h++) {
            poner(0, y + h, 0, tema.muro());
            bloques.put(new BlockPos(0, y + h, 1), Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, Direction.SOUTH));
        }
        for (int[] c : new int[][]{{-3, -3}, {3, -3}, {-3, 3}, {3, 3}}) {
            for (int h = 1; h <= 6; h++) poner(c[0], y + h, c[1], tema.tronco());
            poner(c[0], y + 8, c[1], Blocks.LANTERN);
        }
        cofre(2, y + 8, 0, true);
        cofre(-2, y + 8, 0, true);
        cofre(0, y + 8, -2, true);
        poner(0, y + 8, 0, Blocks.BEACON);
    }

    private void torre(int cx, int cz) {
        for (int y = 1; y <= 11; y++) {
            for (int x = -3; x <= 3; x++) {
                for (int z = -3; z <= 3; z++) {
                    boolean borde = Math.abs(x) == 3 || Math.abs(z) == 3;
                    boolean puerta = y <= 2 && x == 0 && z == 3;
                    boolean ventana = y == 6 && (z == 0 || (x == 0 && z == 3));
                    if (y == 9 && !(x == 0 && z == -2)) poner(cx + x, SUELO + y, cz + z, tema.tablas());
                    else if (borde && !puerta && !ventana && (y < 11 || ((x + z) & 1) == 0))
                        poner(cx + x, SUELO + y, cz + z, tema.muro());
                }
            }
        }
        for (int y = 1; y <= 9; y++)
            bloques.put(new BlockPos(cx, SUELO + y, cz - 2),
                    Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, Direction.SOUTH));
        cofre(cx + 2, SUELO + 1, cz - 2, false);
        cofre(cx + 1, SUELO + 10, cz + 1, false);
    }

    private void casa(int cx, int cz) {
        for (int y = 1; y <= 4; y++)
            for (int x = -4; x <= 4; x++)
                for (int z = -3; z <= 3; z++) {
                    boolean esquina = Math.abs(x) == 4 && Math.abs(z) == 3;
                    boolean borde = Math.abs(x) == 4 || Math.abs(z) == 3;
                    boolean puerta = y <= 2 && x == 0;
                    boolean ventana = y == 2 && (Math.abs(x) == 2 || (Math.abs(x) == 4 && z == 0));
                    if (esquina) poner(cx + x, SUELO + y, cz + z, tema.tronco());
                    else if (borde && ventana) poner(cx + x, SUELO + y, cz + z, Blocks.GLASS);
                    else if (borde && !puerta) poner(cx + x, SUELO + y, cz + z, tema.tablas());
                }
        for (int capa = 0; capa <= 3; capa++)
            for (int x = -5; x <= 5; x++)
                for (int z = -4 + capa; z <= 4 - capa; z++)
                    if (Math.abs(z) >= 3 - capa) poner(cx + x, SUELO + 5 + capa, cz + z, tema.muro());
        poner(cx - 3, SUELO + 1, cz + 2, Blocks.CRAFTING_TABLE);
        cofre(cx + 3, SUELO + 1, cz - 2, false);
        cofre(cx - 3, SUELO + 1, cz - 2, false);
    }

    private void ruinas(int cx, int cz) {
        for (int x = -6; x <= 6; x += 3)
            for (int z = -6; z <= 6; z += 6) {
                int alto = 1 + azar.nextInt(5);
                for (int y = 1; y <= alto; y++)
                    poner(cx + x, SUELO + y, cz + z, azar.nextBoolean() ? tema.muro() : Blocks.MOSSY_COBBLESTONE);
            }
        for (int i = 0; i < 14; i++)
            poner(cx + azar.nextInt(11) - 5, SUELO + 1, cz + azar.nextInt(9) - 4, Blocks.CRACKED_STONE_BRICKS);
        cofre(cx, SUELO + 1, cz, false);
    }

    private void piramide(int cx, int cz) {
        for (int capa = 0; capa < 5; capa++) {
            int r = 5 - capa;
            for (int x = -r; x <= r; x++)
                for (int z = -r; z <= r; z++)
                    poner(cx + x, SUELO + 1 + capa, cz + z, ((x + z) & 3) == 0 ? tema.roca() : tema.muro());
        }
        cofre(cx, SUELO + 6, cz, false);
    }

    private void campamento(int cx, int cz) {
        Block[] lonas = {Blocks.RED_WOOL, Blocks.BLUE_WOOL, Blocks.YELLOW_WOOL};
        int[][] tiendas = {{-4, -3}, {4, -3}, {0, 4}};
        for (int i = 0; i < 3; i++) {
            int tx = cx + tiendas[i][0], tz = cz + tiendas[i][1];
            for (int z = -2; z <= 2; z++) {
                poner(tx - 2, SUELO + 1, tz + z, lonas[i]);
                poner(tx + 2, SUELO + 1, tz + z, lonas[i]);
                poner(tx - 1, SUELO + 2, tz + z, lonas[i]);
                poner(tx + 1, SUELO + 2, tz + z, lonas[i]);
                poner(tx, SUELO + 3, tz + z, lonas[i]);
            }
            cofre(tx, SUELO + 1, tz, false);
        }
        poner(cx, SUELO + 1, cz, Blocks.CAMPFIRE);
        poner(cx + 2, SUELO + 1, cz + 1, Blocks.HAY_BLOCK);
        poner(cx - 2, SUELO + 1, cz, Blocks.BARREL);
    }

    private void puente(int cx, int cz) {
        for (int x = -7; x <= 7; x++) {
            int y = SUELO + 6 - Math.max(0, Math.abs(x) - 2);
            for (int z = -1; z <= 1; z++) {
                poner(cx + x, y, cz + z, tema.tablas());
                if (Math.abs(z) == 1) poner(cx + x, y + 1, cz + z, Blocks.OAK_FENCE);
            }
        }
        for (int x : new int[]{-2, 2})
            for (int y = 1; y <= 5; y++) {
                poner(cx + x, SUELO + y, cz - 1, tema.tronco());
                poner(cx + x, SUELO + y, cz + 1, tema.tronco());
            }
        cofre(cx, SUELO + 7, cz, false);
    }

    private boolean libre(int x, int z) {
        for (int[] p : planos) if (Math.hypot(x - p[0], z - p[1]) < p[2] + 3) return false;
        double d = Math.hypot(x, z);
        return d < radio - 4 && Math.abs(d - radio * 0.82) > 4; // no tapar los puntos de aparición
    }

    private void decoracion() {
        int cantidad = radio * radio / 25;
        for (int i = 0; i < cantidad; i++) {
            int x = azar.nextInt(radio * 2) - radio, z = azar.nextInt(radio * 2) - radio;
            if (!libre(x, z)) continue;
            int y = altura(x, z);
            switch (azar.nextInt(6)) {
                case 0, 1, 2 -> arbol(x, y, z);
                case 3, 4 -> roca(x, y, z);
                default -> {
                    for (int h = 1; h <= 3; h++) poner(x, y + h, z, Blocks.COBBLESTONE_WALL);
                    poner(x, y + 4, z, Blocks.LANTERN);
                }
            }
        }
    }

    private void arbol(int x, int y, int z) {
        int alto = 4 + azar.nextInt(3);
        BlockState hojas = tema.hojas().getDefaultState();
        if (hojas.contains(LeavesBlock.PERSISTENT)) hojas = hojas.with(LeavesBlock.PERSISTENT, true);
        for (int dx = -2; dx <= 2; dx++)
            for (int dy = -1; dy <= 2; dy++)
                for (int dz = -2; dz <= 2; dz++)
                    if (dx * dx + dy * dy * 2 + dz * dz <= 5) bloques.put(new BlockPos(x + dx, y + alto + dy, z + dz), hojas);
        for (int h = 1; h <= alto; h++) poner(x, y + h, z, tema.tronco());
    }

    private void roca(int x, int y, int z) {
        for (int dx = -2; dx <= 2; dx++)
            for (int dy = 0; dy <= 2; dy++)
                for (int dz = -2; dz <= 2; dz++)
                    if (dx * dx + dy * dy + dz * dz <= 3 + azar.nextInt(3)) poner(x + dx, y + 1 + dy, z + dz, tema.roca());
    }

    private void muralla() {
        int r = radio + 1;
        int puntos = (int) (r * 2 * Math.PI * 2);
        for (int i = 0; i < puntos; i++) {
            double a = i * 2 * Math.PI / puntos;
            int x = (int) Math.round(Math.cos(a) * r), z = (int) Math.round(Math.sin(a) * r);
            for (int y = SUELO - 3; y <= SUELO + 2; y++) poner(x, y, z, tema.muro());
            for (int y = SUELO + 4; y <= SUELO + 45; y++) poner(x, y, z, Blocks.BARRIER);
            poner(x, SUELO + 3, z, Math.floorMod(x + z, 9) == 0 ? Blocks.SEA_LANTERN : Blocks.BARRIER);
        }
    }
}
