package com.arenapvp;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LadderBlock;
import net.minecraft.block.LeavesBlock;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Calcula el plano completo de la arena. La misma semilla y radio dan la misma arena. */
public class Arena {
    public static final int SUELO = 64;

    private record Tema(String nombre, Block arriba, Block abajo, Block roca, Block muro, Block tablas,
                        Block tronco, Block hojas, Block camino, Block[] flora) {}

    private static final Tema[] TEMAS = {
            new Tema("Pradera Salvaje", Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.STONE, Blocks.STONE_BRICKS,
                    Blocks.OAK_PLANKS, Blocks.OAK_LOG, Blocks.OAK_LEAVES, Blocks.DIRT_PATH,
                    new Block[]{Blocks.SHORT_GRASS, Blocks.SHORT_GRASS, Blocks.DANDELION, Blocks.POPPY, Blocks.CORNFLOWER}),
            new Tema("Desierto Maldito", Blocks.SAND, Blocks.SANDSTONE, Blocks.SANDSTONE, Blocks.CUT_SANDSTONE,
                    Blocks.ACACIA_PLANKS, Blocks.ACACIA_LOG, Blocks.ACACIA_LEAVES, Blocks.SMOOTH_SANDSTONE,
                    new Block[]{Blocks.DEAD_BUSH, Blocks.DEAD_BUSH, Blocks.CACTUS}),
            new Tema("Cumbres Heladas", Blocks.SNOW_BLOCK, Blocks.DIRT, Blocks.PACKED_ICE, Blocks.DEEPSLATE_BRICKS,
                    Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES, Blocks.GRAVEL,
                    new Block[]{Blocks.SNOW, Blocks.SNOW, Blocks.SNOW}),
            new Tema("Bosque Carmesí", Blocks.CRIMSON_NYLIUM, Blocks.NETHERRACK, Blocks.BLACKSTONE,
                    Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CRIMSON_PLANKS, Blocks.CRIMSON_STEM,
                    Blocks.NETHER_WART_BLOCK, Blocks.SOUL_SOIL,
                    new Block[]{Blocks.CRIMSON_ROOTS, Blocks.CRIMSON_ROOTS, Blocks.CRIMSON_FUNGUS}),
            new Tema("Mesa Ardiente", Blocks.RED_SAND, Blocks.ORANGE_TERRACOTTA, Blocks.TERRACOTTA, Blocks.CUT_RED_SANDSTONE,
                    Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_LOG, Blocks.DARK_OAK_LEAVES, Blocks.SMOOTH_RED_SANDSTONE,
                    new Block[]{Blocks.DEAD_BUSH, Blocks.DEAD_BUSH, Blocks.CACTUS}),
            new Tema("Jardín de Cerezos", Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.TUFF, Blocks.QUARTZ_BRICKS,
                    Blocks.CHERRY_PLANKS, Blocks.CHERRY_LOG, Blocks.CHERRY_LEAVES, Blocks.DIRT_PATH,
                    new Block[]{Blocks.PINK_TULIP, Blocks.ALLIUM, Blocks.SHORT_GRASS, Blocks.SHORT_GRASS}),
            new Tema("El End", Blocks.END_STONE, Blocks.END_STONE, Blocks.OBSIDIAN, Blocks.END_STONE_BRICKS,
                    Blocks.PURPUR_BLOCK, Blocks.PURPUR_PILLAR, Blocks.AMETHYST_BLOCK, Blocks.CRYING_OBSIDIAN,
                    new Block[]{Blocks.END_ROD, Blocks.AMETHYST_CLUSTER}),
            new Tema("Cueva Profunda", Blocks.STONE, Blocks.STONE, Blocks.DEEPSLATE, Blocks.MOSSY_STONE_BRICKS,
                    Blocks.OAK_PLANKS, Blocks.OAK_LOG, Blocks.AZALEA_LEAVES, Blocks.GRAVEL,
                    new Block[]{Blocks.BROWN_MUSHROOM, Blocks.RED_MUSHROOM, Blocks.AMETHYST_CLUSTER}),
            new Tema("Fortaleza Sith", Blocks.BLACKSTONE, Blocks.BASALT, Blocks.OBSIDIAN, Blocks.RED_NETHER_BRICKS,
                    Blocks.CRIMSON_PLANKS, Blocks.POLISHED_BASALT, Blocks.NETHER_WART_BLOCK, Blocks.SMOOTH_BASALT,
                    new Block[]{Blocks.REDSTONE_TORCH, Blocks.CRIMSON_ROOTS}),
            new Tema("Abismo del Warden", Blocks.SCULK, Blocks.DEEPSLATE, Blocks.DEEPSLATE, Blocks.DEEPSLATE_TILES,
                    Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_LOG, Blocks.SCULK, Blocks.POLISHED_DEEPSLATE,
                    new Block[]{Blocks.SCULK_SENSOR, Blocks.SOUL_TORCH}),
            new Tema("Volcán de Lava", Blocks.BASALT, Blocks.BLACKSTONE, Blocks.NETHERRACK, Blocks.NETHER_BRICKS,
                    Blocks.CRIMSON_PLANKS, Blocks.STRIPPED_CRIMSON_STEM, Blocks.SHROOMLIGHT, Blocks.SMOOTH_BASALT,
                    new Block[]{Blocks.CRIMSON_ROOTS, Blocks.CRIMSON_FUNGUS}),
            new Tema("Reino del Cielo", Blocks.WHITE_WOOL, Blocks.LIGHT_GRAY_WOOL, Blocks.CALCITE, Blocks.SMOOTH_QUARTZ,
                    Blocks.BIRCH_PLANKS, Blocks.BIRCH_LOG, Blocks.FLOWERING_AZALEA_LEAVES, Blocks.LIGHT_BLUE_STAINED_GLASS,
                    new Block[]{Blocks.WHITE_TULIP, Blocks.OXEYE_DAISY, Blocks.LILY_OF_THE_VALLEY})
    };

    public static final int TOTAL_TEMAS = TEMAS.length;

    /** Tema que saldría con esta semilla (para anunciar el siguiente mapa sin construirlo). */
    public static int indiceTema(long semilla) {
        return new Random(semilla).nextInt(TEMAS.length);
    }

    public static String nombreTema(long semilla) {
        return TEMAS[indiceTema(semilla)].nombre();
    }

    public final int radio;
    public final long semilla;
    public final String nombre;
    public final boolean islas;
    public final int modo;
    public final boolean ctf;
    public final List<int[]> bases = new ArrayList<>(); // x, y, z del mástil de cada equipo
    public final List<List<int[]>> spawnsEquipo = new ArrayList<>();
    private final Map<Integer, Map<BlockPos, BlockState>> bandera = new HashMap<>();
    public static final String[] PREFIJOS = {"", "Islas PvP · ", "Bandera · "};
    private static final Block[] CONC = {Blocks.RED_CONCRETE, Blocks.BLUE_CONCRETE, Blocks.GREEN_CONCRETE, Blocks.YELLOW_CONCRETE};
    private static final Block[] LANAS = {Blocks.RED_WOOL, Blocks.BLUE_WOOL, Blocks.GREEN_WOOL, Blocks.YELLOW_WOOL};
    private static final Block[] BANDERAS = {Blocks.RED_BANNER, Blocks.BLUE_BANNER, Blocks.GREEN_BANNER, Blocks.YELLOW_BANNER};
    public final List<int[]> spawns = new ArrayList<>(); // x, y, z (solo modo islas)
    public final List<BlockPos> cofresBoveda = new ArrayList<>();
    private boolean bovedaPendiente;
    public final Map<BlockPos, BlockState> bloques = new LinkedHashMap<>();
    public final List<BlockPos> cofres = new ArrayList<>();
    public final List<BlockPos> cofresCentro = new ArrayList<>();

    private final Tema tema;
    private final Random azar;
    private final double fase1, fase2;
    private final List<int[]> planos = new ArrayList<>(); // x, z, radio plano
    private final List<int[]> charcos = new ArrayList<>(); // x, z

    public Arena(int radio, long semilla) {
        this(radio, semilla, 0);
    }

    /** modo: 0 normal, 1 islas, 2 captura la bandera */
    public Arena(int radio, long semilla, int modo) {
        this.modo = modo;
        this.islas = modo == 1;
        this.ctf = modo == 2;
        this.radio = radio;
        this.semilla = semilla;
        this.azar = new Random(semilla);
        this.tema = TEMAS[azar.nextInt(TEMAS.length)];
        this.nombre = PREFIJOS[modo] + tema.nombre();
        this.fase1 = azar.nextDouble() * 10;
        this.fase2 = azar.nextDouble() * 10;
        if (islas) {
            construirIslas();
            return;
        }

        planos.add(new int[]{0, 0, 13});
        double giro = azar.nextDouble() * Math.PI;
        if (ctf) {
            for (int i = 0; i < 6; i++) {
                double a = giro + i * Math.PI * 2 / 6;
                planos.add(new int[]{(int) (Math.cos(a) * radio * 0.42), (int) (Math.sin(a) * radio * 0.42), 7});
            }
            for (int e = 0; e < 4; e++) {
                double a = giro + Math.PI / 4 + e * Math.PI / 2;
                planos.add(new int[]{(int) (Math.cos(a) * radio * 0.8), (int) (Math.sin(a) * radio * 0.8), 10});
            }
        } else {
            for (int i = 0; i < 9; i++) {
                double a = giro + i * Math.PI * 2 / 9;
                planos.add(new int[]{(int) (Math.cos(a) * radio * 0.62), (int) (Math.sin(a) * radio * 0.62), 7});
            }
        }
        int nEstruct = ctf ? 7 : planos.size();

        terreno();
        for (int i = 1; i < planos.size(); i++) camino(planos.get(i)[0], planos.get(i)[1]);
        coliseo();
        List<Integer> tipos = new ArrayList<>(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9));
        java.util.Collections.shuffle(tipos, azar);
        for (int i = 1; i < nEstruct; i++) {
            int x = planos.get(i)[0], z = planos.get(i)[1];
            bovedaPendiente = i % 3 != 0; // 6 de las 9 estructuras tienen un cofre de bóveda
            switch (tipos.get(i - 1)) {
                case 0 -> torre(x, z);
                case 1 -> casa(x, z);
                case 2 -> ruinas(x, z);
                case 3 -> piramide(x, z);
                case 4 -> campamento(x, z);
                case 5 -> puente(x, z);
                case 6 -> molino(x, z);
                case 7 -> fortin(x, z);
                case 8 -> crater(x, z);
                default -> arbolGigante(x, z);
            }
        }
        bovedaPendiente = false;
        if (ctf) for (int e = 0; e < 4; e++) baseCTF(planos.get(7 + e)[0], planos.get(7 + e)[1], e);
        charcos();
        decoracion();
        flora();
        muralla();
        if (tieneTecho()) techo();
    }

    public int altura(int x, int z) {
        double h = 2.5 * Math.sin(x / 9.0 + fase1) * Math.cos(z / 11.0 + fase2) + 1.5 * Math.sin((x + z) / 6.0 + fase2)
                + 0.9 * Math.sin(x / 3.3 + fase1 * 2) * Math.sin(z / 3.7 + fase2 * 2);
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
        BlockPos pos = new BlockPos(x, y, z);
        if (centro) cofresCentro.add(pos);
        else if (bovedaPendiente) {
            cofresBoveda.add(pos);
            bovedaPendiente = false;
        } else cofres.add(pos);
    }

    private void terreno() {
        for (int x = -radio; x <= radio; x++) {
            for (int z = -radio; z <= radio; z++) {
                double d = Math.hypot(x, z);
                if (d > radio) continue;
                int h = altura(x, z);
                int fondo = SUELO - 9 - (int) ((1 - d / radio) * 6) - azar.nextInt(2);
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


    // ---------------- Estructuras nuevas ----------------

    private void molino(int cx, int cz) {
        for (int y = 1; y <= 8; y++)
            for (int x = -3; x <= 3; x++)
                for (int z = -3; z <= 3; z++) {
                    int d = x * x + z * z;
                    if (d > 10 || d <= 5) continue;
                    if (y <= 2 && x == 0 && z == -3) continue; // puerta
                    poner(cx + x, SUELO + y, cz + z, y == 4 && (x + z) % 2 == 0 ? Blocks.GLASS : tema.muro());
                }
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++)
                if (x * x + z * z <= 10 && !(x == 0 && z == 2)) poner(cx + x, SUELO + 5, cz + z, tema.tablas());
        for (int capa = 0; capa < 3; capa++)
            for (int x = -3 + capa; x <= 3 - capa; x++)
                for (int z = -3 + capa; z <= 3 - capa; z++)
                    if (x * x + z * z <= 10) poner(cx + x, SUELO + 9 + capa, cz + z, tema.tablas());
        for (int y = 1; y <= 6; y++)
            bloques.put(new BlockPos(cx, SUELO + y, cz + 2),
                    Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, Direction.NORTH));
        for (int i = -4; i <= 4; i++) {
            poner(cx + i, SUELO + 7, cz + 4, Blocks.OAK_FENCE);
            poner(cx, SUELO + 7 + i, cz + 4, Blocks.OAK_FENCE);
        }
        for (int i = 1; i <= 4; i++) {
            poner(cx + i, SUELO + 8, cz + 4, Blocks.WHITE_WOOL);
            poner(cx - i, SUELO + 6, cz + 4, Blocks.WHITE_WOOL);
            poner(cx + 1, SUELO + 7 + i, cz + 4, Blocks.WHITE_WOOL);
            poner(cx - 1, SUELO + 7 - i, cz + 4, Blocks.WHITE_WOOL);
        }
        cofre(cx + 1, SUELO + 1, cz, false);
        cofre(cx - 1, SUELO + 6, cz - 1, false);
    }

    private void fortin(int cx, int cz) {
        for (int x = -5; x <= 5; x++)
            for (int z = -5; z <= 5; z++) {
                if (Math.abs(x) != 5 && Math.abs(z) != 5) continue;
                for (int y = 1; y <= 4; y++) {
                    if (z == 5 && Math.abs(x) <= 1 && y <= 3) continue; // puerta
                    boolean tronera = y == 3 && (x + z) % 3 == 0;
                    poner(cx + x, SUELO + y, cz + z, tronera ? Blocks.IRON_BARS : tema.muro());
                }
                if (((x + z) & 1) == 0) poner(cx + x, SUELO + 5, cz + z, tema.muro());
            }
        for (int sx : new int[]{-5, 5})
            for (int sz : new int[]{-5, 5}) {
                for (int y = 5; y <= 7; y++) poner(cx + sx, SUELO + y, cz + sz, tema.muro());
                poner(cx + sx, SUELO + 8, cz + sz, Blocks.LANTERN);
            }
        poner(cx - 3, SUELO + 1, cz + 3, Blocks.HAY_BLOCK);
        poner(cx + 3, SUELO + 1, cz + 3, Blocks.BARREL);
        poner(cx, SUELO + 1, cz, Blocks.CAMPFIRE);
        cofre(cx - 4, SUELO + 1, cz - 4, false);
        cofre(cx + 4, SUELO + 1, cz - 4, false);
        cofre(cx, SUELO + 1, cz - 4, false);
    }

    private void crater(int cx, int cz) {
        for (int x = -6; x <= 6; x++)
            for (int z = -6; z <= 6; z++) {
                double d = Math.hypot(x, z);
                if (d <= 4) {
                    for (int y = SUELO - 3; y <= SUELO + 3; y++) bloques.put(new BlockPos(cx + x, y, cz + z), Blocks.AIR.getDefaultState());
                    poner(cx + x, SUELO - 4, cz + z, azar.nextInt(4) == 0 ? Blocks.MAGMA_BLOCK : Blocks.BLACKSTONE);
                } else if (d <= 5.6) {
                    for (int h = 1; h <= 1 + azar.nextInt(2); h++) poner(cx + x, SUELO + h, cz + z, tema.roca());
                }
            }
        for (int y = SUELO - 3; y <= SUELO; y++)
            bloques.put(new BlockPos(cx + 4, y, cz), Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, Direction.WEST));
        poner(cx - 2, SUELO - 3, cz + 2, Blocks.TNT);
        poner(cx + 1, SUELO - 3, cz - 2, Blocks.TNT);
        cofre(cx, SUELO - 3, cz, false);
        cofre(cx - 1, SUELO - 3, cz, false);
    }

    private void arbolGigante(int cx, int cz) {
        BlockState hojas = tema.hojas().getDefaultState();
        if (hojas.contains(LeavesBlock.PERSISTENT)) hojas = hojas.with(LeavesBlock.PERSISTENT, true);
        for (int dx = -6; dx <= 6; dx++)
            for (int dy = -4; dy <= 4; dy++)
                for (int dz = -6; dz <= 6; dz++)
                    if (dx * dx + dy * dy * 2 + dz * dz <= 30 + azar.nextInt(6))
                        bloques.put(new BlockPos(cx + dx, SUELO + 17 + dy, cz + dz), hojas);
        for (int y = 1; y <= 18; y++)
            for (int x = 0; x <= 1; x++)
                for (int z = 0; z <= 1; z++) poner(cx + x, SUELO + y, cz + z, tema.tronco());
        for (int x = -3; x <= 4; x++)
            for (int z = -3; z <= 4; z++) {
                boolean tronco = x >= 0 && x <= 1 && z >= 0 && z <= 1;
                boolean agujero = x == 0 && z == 2;
                if (!tronco && !agujero) poner(cx + x, SUELO + 12, cz + z, tema.tablas());
            }
        for (int y = 1; y <= 12; y++)
            bloques.put(new BlockPos(cx, SUELO + y, cz + 2), Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, Direction.SOUTH));
        cofre(cx - 2, SUELO + 13, cz - 2, false);
        cofre(cx + 3, SUELO + 13, cz + 3, false);
        poner(cx + 3, SUELO + 13, cz - 2, Blocks.LANTERN);
    }



    // ---------------- Captura la bandera ----------------

    private void banderaBloque(int e, int x, int y, int z, Block b) {
        BlockPos pos = new BlockPos(x, y, z);
        BlockState st = b.getDefaultState();
        bloques.put(pos, st);
        bandera.computeIfAbsent(e, k -> new LinkedHashMap<>()).put(pos, st);
    }

    public void ponerBandera(ServerWorld w, int e) {
        Map<BlockPos, BlockState> m = bandera.get(e);
        if (m != null) m.forEach((pos, st) -> w.setBlockState(pos, st));
    }

    public void quitarBandera(ServerWorld w, int e) {
        Map<BlockPos, BlockState> m = bandera.get(e);
        if (m != null) for (BlockPos pos : m.keySet()) w.setBlockState(pos, Blocks.AIR.getDefaultState());
    }

    private void baseCTF(int cx, int cz, int e) {
        final int y = SUELO;
        double ang = Math.atan2(-cz, -cx); // la entrada mira al centro
        int gx = (int) Math.round(cx + Math.cos(ang) * 9), gz = (int) Math.round(cz + Math.sin(ang) * 9);
        for (int x = -10; x <= 10; x++)
            for (int z = -10; z <= 10; z++) {
                double d = Math.hypot(x, z);
                if (d <= 8.5) {
                    Block b = d <= 2.5 ? Blocks.GOLD_BLOCK : d <= 6 ? (((x + z) & 1) == 0 ? CONC[e] : tema.muro()) : tema.muro();
                    poner(cx + x, y, cz + z, b);
                    poner(cx + x, y - 1, cz + z, tema.muro());
                } else if (d <= 9.6 && Math.hypot(cx + x - gx, cz + z - gz) > 2.6) {
                    int alto = 3 + (((x + z) & 1) == 0 ? 1 : 0);
                    for (int h = 1; h <= alto; h++) poner(cx + x, y + h, cz + z, h == alto ? CONC[e] : tema.muro());
                }
            }
        for (int sx : new int[]{-6, 6})
            for (int sz : new int[]{-6, 6}) {
                for (int h = 1; h <= 6; h++) poner(cx + sx, y + h, cz + sz, tema.tronco());
                poner(cx + sx, y + 7, cz + sz, LANAS[e]);
                poner(cx + sx, y + 8, cz + sz, Blocks.LANTERN);
            }
        // Mástil y bandera en 3D: tela de lana de dos capas, banner arriba
        for (int h = 1; h <= 9; h++) poner(cx, y + h, cz, Blocks.OAK_FENCE);
        banderaBloque(e, cx, y + 10, cz, BANDERAS[e]);
        for (int fila = 0; fila < 4; fila++)
            for (int k = 1; k <= 6 - fila; k++)
                for (int capa = 0; capa < 2; capa++)
                    banderaBloque(e, cx + k, y + 9 - fila, cz + capa, LANAS[e]);
        for (int h = 1; h <= 2; h++) poner(cx, y + h, cz, Blocks.OAK_FENCE);
        int ox = (int) Math.round(cx - Math.cos(ang) * 5), oz = (int) Math.round(cz - Math.sin(ang) * 5);
        cofre(ox, y + 1, oz, false);
        List<int[]> sp = new ArrayList<>();
        for (int[] o : new int[][]{{3, 3}, {-3, 3}, {3, -3}, {-3, -3}}) sp.add(new int[]{cx + o[0], y + 1, cz + o[1]});
        spawnsEquipo.add(sp);
        bases.add(new int[]{cx, y, cz});
    }

    // ---------------- Modo islas (estilo SkyWars) ----------------

    /** Isla de borde irregular con base cónica, vegetación, cristales y raíces colgantes. */
    private int isla(int cx, int cz, int r, int y) {
        double f1 = azar.nextDouble() * 6, f2 = azar.nextDouble() * 6;
        BlockState hojas = tema.hojas().getDefaultState();
        if (hojas.contains(LeavesBlock.PERSISTENT)) hojas = hojas.with(LeavesBlock.PERSISTENT, true);
        for (int dx = -r - 3; dx <= r + 3; dx++)
            for (int dz = -r - 3; dz <= r + 3; dz++) {
                double d = Math.hypot(dx, dz), a = Math.atan2(dz, dx);
                double borde = r * (1 + 0.16 * Math.sin(3 * a + f1) + 0.1 * Math.sin(5 * a + f2));
                if (d > borde) continue;
                boolean orilla = d > borde - 1.3;
                poner(cx + dx, y, cz + dz, d < 1.6 || (orilla && azar.nextInt(3) == 0) ? tema.camino() : tema.arriba());
                poner(cx + dx, y - 1, cz + dz, tema.abajo());
                poner(cx + dx, y - 2, cz + dz, tema.abajo());
                int hondo = (int) ((borde - d) * 1.5) + 2 + azar.nextInt(2);
                for (int k = 3; k <= 2 + hondo; k++) {
                    int t = azar.nextInt(18);
                    poner(cx + dx, y - k, cz + dz, t == 0 ? Blocks.AMETHYST_BLOCK : t == 1 ? Blocks.CALCITE : tema.roca());
                }
                if (orilla && azar.nextInt(4) == 0)
                    bloques.putIfAbsent(new BlockPos(cx + dx, y - 3 - hondo, cz + dz), Blocks.HANGING_ROOTS.getDefaultState());
                if (d > 1.6 && d < borde - 1) {
                    int t = azar.nextInt(40);
                    if (t < 7) bloques.putIfAbsent(new BlockPos(cx + dx, y + 1, cz + dz),
                            tema.flora()[azar.nextInt(tema.flora().length)].getDefaultState());
                    else if (t == 7 && r >= 4) {
                        bloques.put(new BlockPos(cx + dx, y + 1, cz + dz), hojas);
                        bloques.put(new BlockPos(cx + dx + 1, y + 1, cz + dz), hojas);
                        bloques.put(new BlockPos(cx + dx, y + 2, cz + dz), hojas);
                    }
                }
            }
        // Farola en el borde
        if (r >= 4) {
            double a = azar.nextDouble() * Math.PI * 2;
            int fx = cx + (int) Math.round(Math.cos(a) * (r - 1.5)), fz = cz + (int) Math.round(Math.sin(a) * (r - 1.5));
            for (int h = 1; h <= 3; h++) poner(fx, y + h, fz, Blocks.OAK_FENCE);
            poner(fx, y + 4, fz, Blocks.LANTERN);
        }
        return y;
    }

    /** Piedras sueltas flotando entre dos puntos: ruta sugerida, no un puente completo. */
    private void piedras(int x0, int y0, int z0, int x1, int y1, int z1) {
        for (double t = 0.2; t < 0.85; t += 0.09) {
            if (azar.nextInt(10) < 3) continue;
            int x = (int) Math.round(x0 + (x1 - x0) * t), z = (int) Math.round(z0 + (z1 - z0) * t);
            int y = (int) Math.round(y0 + (y1 - y0) * t);
            poner(x, y, z, tema.muro());
            if (azar.nextInt(5) == 0) poner(x, y + 1, z, Blocks.LANTERN);
        }
    }

    private void arbolito(int x, int y, int z) {
        BlockState hojas = tema.hojas().getDefaultState();
        if (hojas.contains(LeavesBlock.PERSISTENT)) hojas = hojas.with(LeavesBlock.PERSISTENT, true);
        for (int dx = -2; dx <= 2; dx++)
            for (int dy = -1; dy <= 2; dy++)
                for (int dz = -2; dz <= 2; dz++)
                    if (dx * dx + dy * dy * 2 + dz * dz <= 5) bloques.put(new BlockPos(x + dx, y + 5 + dy, z + dz), hojas);
        for (int h = 1; h <= 5; h++) poner(x, y + h, z, tema.tronco());
    }

    private void construirIslas() {
        int n = radio >= 65 ? 16 : 12;
        double giro = azar.nextDouble() * Math.PI;
        // Islas de salida: una por jugador, con dos cofres
        for (int i = 0; i < n; i++) {
            double a = giro + i * Math.PI * 2 / n;
            int cx = (int) (Math.cos(a) * radio * 0.72), cz = (int) (Math.sin(a) * radio * 0.72);
            int y = SUELO + (i % 3) * 2;
            isla(cx, cz, 5, y);
            spawns.add(new int[]{cx, y + 1, cz});
            int lx = (int) Math.round(Math.cos(a)), lz = (int) Math.round(Math.sin(a));
            arbolito(cx + lx * 3, y, cz + lz * 3);
            cofre(cx - lx * 3 - lz * 2, y + 1, cz - lz * 3 + lx * 2, false);
            cofre(cx - lx * 3 + lz * 2, y + 1, cz - lz * 3 - lx * 2, false);
            poner(cx, y, cz, Blocks.GOLD_BLOCK);
            double am = giro + Math.PI / n + (i * 6 / n) * Math.PI * 2 / 6;
            piedras(cx, y, cz, (int) (Math.cos(am) * radio * 0.42), SUELO + 7, (int) (Math.sin(am) * radio * 0.42));
        }
        // Islas intermedias: cofres buenos repartidos, no solo en el centro
        int m = 6;
        for (int i = 0; i < m; i++) {
            double a = giro + Math.PI / n + i * Math.PI * 2 / m;
            int cx = (int) (Math.cos(a) * radio * 0.42), cz = (int) (Math.sin(a) * radio * 0.42);
            int y = SUELO + 7;
            isla(cx, cz, 3, y);
            if (i % 2 == 0) bovedaPendiente = true;
            cofre(cx, y + 1, cz, false);
            bovedaPendiente = false;
            poner(cx, y + 2, cz, Blocks.LANTERN);
        }
        // Isla central: buen botín, pero no decide la partida
        int yc = SUELO + 3;
        isla(0, 0, 9, yc);
        for (int[] c : new int[][]{{-5, -5}, {5, -5}, {-5, 5}, {5, 5}}) {
            for (int h = 1; h <= 5; h++) poner(c[0], yc + h, c[1], tema.tronco());
            poner(c[0], yc + 6, c[1], Blocks.LANTERN);
        }
        cofre(2, yc + 1, 0, true);
        cofre(-2, yc + 1, 0, true);
        cofre(0, yc + 1, -2, true);
        poner(0, yc + 1, 2, Blocks.BEACON);
    }

    // ---------------- Charcos y flora ----------------

    private boolean despejado(int x, int z, int margen) {
        for (int[] p : planos) if (Math.hypot(x - p[0], z - p[1]) < p[2] + margen + 2) return false;
        for (int i = 1; i < planos.size(); i++) {
            double tx = planos.get(i)[0], tz = planos.get(i)[1];
            double t = Math.max(0, Math.min(1, (x * tx + z * tz) / (tx * tx + tz * tz)));
            if (Math.hypot(x - t * tx, z - t * tz) < margen) return false;
        }
        for (int[] c : charcos) if (Math.hypot(x - c[0], z - c[1]) < 14) return false;
        return Math.hypot(x, z) < radio * 0.7;
    }

    private Block liquido() {
        return switch (tema.nombre()) {
            case "Volcán de Lava", "Fortaleza Sith" -> Blocks.LAVA;
            case "El End", "Abismo del Warden", "Reino del Cielo" -> null;
            default -> Blocks.WATER;
        };
    }

    private boolean tieneTecho() {
        return tema.nombre().equals("Cueva Profunda") || tema.nombre().equals("Abismo del Warden");
    }

    /** Techo de roca con estalactitas y luces para las cuevas. */
    private void techo() {
        Block luz = tema.nombre().equals("Cueva Profunda") ? Blocks.GLOWSTONE : Blocks.SOUL_LANTERN;
        int base = SUELO + 40;
        for (int x = -radio; x <= radio; x++)
            for (int z = -radio; z <= radio; z++) {
                if (Math.hypot(x, z) > radio) continue;
                int y = base + (int) Math.round(Math.sin(x / 7.0 + fase1) * Math.cos(z / 8.0 + fase2) * 1.5);
                poner(x, y, z, tema.roca());
                poner(x, y + 1, z, tema.roca());
                if (x % 6 == 0 && z % 6 == 0) {
                    poner(x, y - 1, z, luz);
                } else if (azar.nextInt(14) == 0) {
                    int largo = 2 + azar.nextInt(5);
                    for (int k = 1; k <= largo; k++) poner(x, y - k, z, tema.roca());
                }
            }
    }

    private void charcos() {
        Block liq = liquido();
        if (liq == null) return;
        int cuantos = (liq == Blocks.LAVA ? 4 : 2) + radio / 30;
        for (int intento = 0; intento < 80 && charcos.size() < cuantos; intento++) {
            double a = azar.nextDouble() * Math.PI * 2, d = radio * (0.28 + azar.nextDouble() * 0.38);
            int x = (int) (Math.cos(a) * d), z = (int) (Math.sin(a) * d);
            if (!despejado(x, z, 8)) continue;
            charcos.add(new int[]{x, z});
            int r = 3 + azar.nextInt(2);
            int hmin = 999;
            for (int dx = -r - 2; dx <= r + 2; dx++)
                for (int dz = -r - 2; dz <= r + 2; dz++) hmin = Math.min(hmin, altura(x + dx, z + dz));
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    double dd = Math.hypot(dx, dz);
                    if (dd > r) continue;
                    int h = altura(x + dx, z + dz);
                    for (int y = hmin; y <= h + 1; y++) bloques.put(new BlockPos(x + dx, y, z + dz), Blocks.AIR.getDefaultState());
                    poner(x + dx, hmin - 2, z + dz, liq == Blocks.LAVA ? Blocks.BLACKSTONE : Blocks.CLAY);
                    poner(x + dx, hmin - 1, z + dz, liq);
                    if (liq == Blocks.WATER && dd < r - 0.5 && azar.nextInt(5) == 0) poner(x + dx, hmin, z + dz, Blocks.LILY_PAD);
                }
        }
    }

    private void flora() {
        int cantidad = radio * radio / 3;
        for (int i = 0; i < cantidad; i++) {
            int x = azar.nextInt(radio * 2) - radio, z = azar.nextInt(radio * 2) - radio;
            if (Math.hypot(x, z) > radio - 2) continue;
            int y = altura(x, z);
            BlockPos suelo = new BlockPos(x, y, z), arriba = suelo.up();
            BlockState base = bloques.get(suelo);
            if (base == null || !base.isOf(tema.arriba()) || bloques.containsKey(arriba)) continue;
            bloques.put(arriba, tema.flora()[azar.nextInt(tema.flora().length)].getDefaultState());
        }
    }

    private boolean libre(int x, int z) {
        for (int[] p : planos) if (Math.hypot(x - p[0], z - p[1]) < p[2] + 3) return false;
        for (int[] c : charcos) if (Math.hypot(x - c[0], z - c[1]) < 9) return false;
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
            for (int y = SUELO - 9; y <= SUELO + 2; y++) poner(x, y, z, tema.muro());
            for (int y = SUELO + 4; y <= SUELO + 45; y++) poner(x, y, z, Blocks.BARRIER);
            poner(x, SUELO + 3, z, Math.floorMod(x + z, 9) == 0 ? Blocks.SEA_LANTERN : Blocks.BARRIER);
        }
    }
}
