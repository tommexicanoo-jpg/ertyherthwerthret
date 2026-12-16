package com.arenapvp;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LadderBlock;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.util.math.Direction;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class Eventos {
    public record Evento(String id, String nombre, String descripcion, String color, int segundos,
                         Consumer<Partida> iniciar, Consumer<Partida> terminar) {}

    private static final List<Evento> LISTA = new ArrayList<>();

    static {
        // Lluvias
        uno("lluvia_armas", "LLUVIA DE ARMAS", "¡Recoge lo que puedas!", "§6", g -> lluvia(g, 35, () -> Armas.arma(g.mundo())));
        uno("banquete", "BANQUETE", "Llueve comida", "§a", g -> lluvia(g, 30, Armas::comida));
        uno("chatarra", "LLUVIA DE TRASTOS", "Perlas, telarañas y más", "§e", g -> lluvia(g, 30, Armas::objeto));
        uno("yunques", "YUNQUES DEL CIELO", "¡Mira arriba!", "§7", g -> cerca(g, 5, 7, (p, pos) -> {
            FallingBlockEntity y = FallingBlockEntity.spawnFromBlock(g.mundo(), pos.up(18), Blocks.ANVIL.getDefaultState());
            y.setHurtEntities(1.0f, 12);
        }));
        uno("meteoritos", "METEORITOS", "Llueve TNT", "§c", g -> cerca(g, 3, 9, (p, pos) -> {
            TntEntity tnt = new TntEntity(g.mundo(), pos.getX() + 0.5, pos.getY() + 20, pos.getZ() + 0.5, null);
            tnt.setFuse(55 + g.azar.nextInt(25));
            g.mundo().spawnEntity(tnt);
        }));
        uno("rayos", "IRA DE LOS DIOSES", "Caen rayos", "§b", g -> cerca(g, 3, 5, (p, pos) -> {
            LightningEntity rayo = EntityType.LIGHTNING_BOLT.create(g.mundo());
            if (rayo == null) return;
            rayo.refreshPositionAfterTeleport(Vec3d.ofBottomCenter(pos));
            g.mundo().spawnEntity(rayo);
        }));

        // Criaturas
        uno("zombis", "HORDA ZOMBI", "No estás solo", "§2", g -> mobs(g, EntityType.ZOMBIE, 3));
        uno("creepers", "SSSSSORPRESA", "Creepers sueltos", "§a", g -> mobs(g, EntityType.CREEPER, 1));
        uno("slimes", "GELATINA", "Slimes por todos lados", "§a", g -> mobs(g, EntityType.SLIME, 3));
        uno("gallinas", "APOCALIPSIS GALLINA", "Po po po po", "§f", g -> mobs(g, EntityType.CHICKEN, 15));
        uno("abejas", "¡ABEJAS!", "Y vienen enojadas", "§e", g -> mobs(g, EntityType.BEE, 4));

        // Cambios de física (duran un rato)
        atributo("gigantes", "SOMOS GIGANTES", "Todos enormes", "§d", EntityAttributes.GENERIC_SCALE, 2.0, 20);
        atributo("enanos", "ENCOGIDOS", "Todos chiquitos", "§d", EntityAttributes.GENERIC_SCALE, 0.4, 20);
        atributo("luna", "GRAVEDAD LUNAR", "Flota como astronauta", "§b", EntityAttributes.GENERIC_GRAVITY, 0.025, 20);
        atributo("pesado", "SÚPER GRAVEDAD", "Nadie salta bien", "§8", EntityAttributes.GENERIC_GRAVITY, 0.16, 15);
        atributo("titanes", "VIDA DOBLE", "20 corazones", "§c", EntityAttributes.GENERIC_MAX_HEALTH, 40, 30);
        atributo("cristal", "DE CRISTAL", "Solo 5 corazones", "§4", EntityAttributes.GENERIC_MAX_HEALTH, 10, 15);

        // Efectos
        efecto("velocidad", "CAFEÍNA", "Velocidad extrema", "§b", StatusEffects.SPEED, 15, 3);
        efecto("saltos", "CANGUROS", "Súper salto", "§a", StatusEffects.JUMP_BOOST, 15, 4);
        efecto("apagon", "APAGÓN", "¿Quién apagó la luz?", "§8", StatusEffects.DARKNESS, 10, 0);
        efecto("brillo", "SIN ESCONDITE", "Todos brillan", "§e", StatusEffects.GLOWING, 15, 0);
        efecto("fantasmas", "FANTASMAS", "Invisibles (casi)", "§7", StatusEffects.INVISIBILITY, 12, 0);
        efecto("furia", "FURIA", "Todos pegan más fuerte", "§c", StatusEffects.STRENGTH, 12, 0);
        efecto("mareo", "MAREO", "El mundo da vueltas", "§5", StatusEffects.NAUSEA, 10, 0);
        efecto("curacion", "BENDICIÓN", "Regeneración", "§d", StatusEffects.REGENERATION, 8, 1);

        // Locuras
        uno("cambio", "¡CAMBIO!", "Todos cambian de lugar", "§5", g -> {
            List<ServerPlayerEntity> l = g.jugadoresVivos();
            List<Vec3d> sitios = l.stream().map(ServerPlayerEntity::getPos).toList();
            for (int i = 0; i < l.size(); i++) {
                Vec3d v = sitios.get((i + 1) % l.size());
                l.get(i).teleport(g.mundo(), v.x, v.y, v.z, l.get(i).getYaw(), l.get(i).getPitch());
            }
        });
        uno("ruleta", "RULETA DE MOCHILAS", "Se intercambian los inventarios", "§5", g -> {
            List<ServerPlayerEntity> l = g.jugadoresVivos();
            List<List<ItemStack>> copias = new ArrayList<>();
            for (ServerPlayerEntity p : l) {
                List<ItemStack> c = new ArrayList<>();
                for (int s = 0; s < p.getInventory().size(); s++) c.add(p.getInventory().getStack(s).copy());
                copias.add(c);
            }
            for (int i = 0; i < l.size(); i++) {
                List<ItemStack> c = copias.get((i + 1) % l.size());
                for (int s = 0; s < c.size(); s++) l.get(i).getInventory().setStack(s, c.get(s));
                l.get(i).currentScreenHandler.sendContentUpdates();
            }
        });
        uno("regalo", "REGALO SORPRESA", "Un arma para cada uno", "§6", g -> {
            for (ServerPlayerEntity p : g.jugadoresVivos()) p.getInventory().offerOrDrop(Armas.arma(g.mundo()));
        });
        uno("catapulta", "CATAPULTA", "¡A volar!", "§b", g -> {
            for (ServerPlayerEntity p : g.jugadoresVivos()) {
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 160, 0));
                empujar(p, 0, 1.8, 0);
            }
        });
        uno("huracan", "HURACÁN", "El viento te arrastra", "§f", g -> {
            double a = g.azar.nextDouble() * Math.PI * 2;
            for (ServerPlayerEntity p : g.jugadoresVivos()) empujar(p, Math.cos(a) * 2, 0.8, Math.sin(a) * 2);
        });
        uno("atraccion", "AGUJERO NEGRO", "Todos al centro", "§5", g -> {
            for (ServerPlayerEntity p : g.jugadoresVivos())
                empujar(p, -p.getX() * 0.07, 1.0, -p.getZ() * 0.07);
        });
        uno("buscado", "SE BUSCA", "Alguien es muy peligroso... y visible", "§4", g -> {
            List<ServerPlayerEntity> l = g.jugadoresVivos();
            if (l.isEmpty()) return;
            ServerPlayerEntity p = l.get(g.azar.nextInt(l.size()));
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 400, 0));
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, 400, 0));
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 400, 1));
            g.anunciar("§4Se busca a §l" + p.getName().getString());
        });
        uno("suministro", "CAJA DE SUMINISTROS", "Botín legendario cerca del centro", "§6", g -> {
            int r = Math.max(2, (int) (g.zona * 0.5));
            int x = g.azar.nextInt(r * 2) - r, z = g.azar.nextInt(r * 2) - r;
            BlockPos pos = new BlockPos(x, 100, z);
            while (pos.getY() > 50 && g.mundo().getBlockState(pos.down()).isAir()) pos = pos.down();
            g.mundo().setBlockState(pos, Blocks.CHEST.getDefaultState());
            g.llenar(pos, true);
            g.mundo().setBlockState(pos.down(), Blocks.SEA_LANTERN.getDefaultState());
            g.anunciar("§6📦 Caja en §e" + x + ", " + pos.getY() + ", " + z);
            LightningEntity rayo = EntityType.LIGHTNING_BOLT.create(g.mundo());
            if (rayo == null) return;
            rayo.setCosmetic(true);
            rayo.refreshPositionAfterTeleport(Vec3d.ofBottomCenter(pos.up()));
            g.mundo().spawnEntity(rayo);
        });
        uno("lava", "EL SUELO QUEMA", "¡No te quedes quieto!", "§c", g -> {
            for (ServerPlayerEntity p : g.jugadoresVivos()) {
                BlockPos c = p.getBlockPos().down();
                for (int x = -4; x <= 4; x++)
                    for (int z = -4; z <= 4; z++) {
                        BlockPos pos = c.add(x, 0, z);
                        var estado = g.mundo().getBlockState(pos);
                        if (!estado.isAir() && g.mundo().getBlockEntity(pos) == null)
                            g.mundo().setBlockState(pos, Blocks.MAGMA_BLOCK.getDefaultState());
                    }
            }
        });
        uno("jaula", "TELARAÑAS", "Quedaste pegado", "§f", g -> {
            for (ServerPlayerEntity p : g.jugadoresVivos())
                if (g.mundo().getBlockState(p.getBlockPos()).isAir())
                    g.mundo().setBlockState(p.getBlockPos(), Blocks.COBWEB.getDefaultState());
        });
        uno("perlas", "TELETRANSPORTE", "Perlas para todos", "§3", g -> {
            for (ServerPlayerEntity p : g.jugadoresVivos()) p.getInventory().offerOrDrop(new ItemStack(Items.ENDER_PEARL, 3));
        });

        // ---------- Más lluvias ----------
        uno("flechas", "LLUVIA DE FLECHAS", "Recoge munición", "§e", g -> lluvia(g, 30, () -> new ItemStack(Items.ARROW, 10)));
        uno("viento", "RÁFAGAS", "Cargas de viento para todos", "§f", g -> lluvia(g, 25, () -> new ItemStack(Items.WIND_CHARGE, 6)));
        uno("impulsos", "LLUVIA DE IMPULSO", "Granadas, patas y planeadores", "§a", g -> lluvia(g, 25, Armas::movimiento));
        uno("granizo", "GRANIZO", "Bloques de hielo del cielo", "§b", g -> cerca(g, 6, 8, (p, pos) -> {
            FallingBlockEntity b = FallingBlockEntity.spawnFromBlock(g.mundo(), pos.up(20), Blocks.PACKED_ICE.getDefaultState());
            b.setHurtEntities(1.0f, 6);
        }));
        uno("bombardeo", "BOMBARDEO", "El centro de la arena arde", "§4", g -> {
            int r = Math.max(6, (int) g.zona);
            for (int i = 0; i < 22; i++) {
                double a = g.azar.nextDouble() * Math.PI * 2, d = Math.sqrt(g.azar.nextDouble()) * r;
                TntEntity tnt = new TntEntity(g.mundo(), Math.cos(a) * d, 95, Math.sin(a) * d, null);
                tnt.setFuse(40 + g.azar.nextInt(60));
                g.mundo().spawnEntity(tnt);
            }
        });
        uno("patata", "PATATA CALIENTE", "A alguien le explota el suelo", "§c", g -> {
            List<ServerPlayerEntity> l = g.jugadoresVivos();
            if (l.isEmpty()) return;
            ServerPlayerEntity p = l.get(g.azar.nextInt(l.size()));
            TntEntity tnt = new TntEntity(g.mundo(), p.getX(), p.getY(), p.getZ(), null);
            tnt.setFuse(70);
            g.mundo().spawnEntity(tnt);
            g.anunciar("§c¡A §l" + p.getName().getString() + " §cle va a explotar el suelo!");
        });

        // ---------- Más criaturas ----------
        uno("esqueletos", "CEMENTERIO", "Esqueletos con arco", "§7", g -> mobs(g, EntityType.SKELETON, 2));
        uno("aranas", "NIDO DE ARAÑAS", "Trepan por todos lados", "§8", g -> mobs(g, EntityType.SPIDER, 2));
        uno("vex", "ESPÍRITUS", "Atraviesan paredes", "§b", g -> mobs(g, EntityType.VEX, 2));
        uno("saqueadores", "SAQUEADORES", "Ballestas en mano", "§6", g -> mobs(g, EntityType.PILLAGER, 1));
        uno("brujas", "AQUELARRE", "Pociones voladoras", "§5", g -> mobs(g, EntityType.WITCH, 1));
        uno("blazes", "FUEGO ENEMIGO", "Blazes sueltos", "§6", g -> mobs(g, EntityType.BLAZE, 1));
        uno("plaga", "PLAGA", "Pececillos de plata", "§7", g -> mobs(g, EntityType.SILVERFISH, 6));

        // ---------- Más física ----------
        atributo("canguro", "PATAS DE RESORTE", "Saltas el triple", "§a", EntityAttributes.GENERIC_JUMP_STRENGTH, 1.1, 20);
        atributo("brazos", "BRAZOS LARGOS", "Golpeas desde lejos", "§6", EntityAttributes.PLAYER_ENTITY_INTERACTION_RANGE, 7.0, 20);

        // ---------- Más efectos ----------
        efecto("plumas", "PLUMAS", "Caída lenta", "§f", StatusEffects.SLOW_FALLING, 20, 0);
        efecto("escudo", "ESCUDO DORADO", "Absorción extra", "§6", StatusEffects.ABSORPTION, 20, 3);
        efecto("debiles", "RESACA", "Todos pegan flojito", "§8", StatusEffects.WEAKNESS, 15, 1);
        efecto("lentos", "MELAZA", "Todos lentos", "§8", StatusEffects.SLOWNESS, 10, 1);
        efecto("ascensor", "ASCENSOR", "Subes... y luego bajas", "§d", StatusEffects.LEVITATION, 3, 2);

        // ---------- Pisos temporales ----------
        temporal("hielo", "PISTA DE HIELO", "Todo resbala", "§b", 14, Blocks.BLUE_ICE, g -> suelos(g, 7));
        temporal("rebote", "TRAMPOLINES", "El suelo rebota", "§a", 14, Blocks.SLIME_BLOCK, g -> suelos(g, 6));
        temporal("miel", "PANTANO DE MIEL", "Pegajoso", "§6", 14, Blocks.HONEY_BLOCK, g -> suelos(g, 6));
        temporal("muro", "MURO DE CRISTAL", "La arena se parte en dos", "§d", 15, Blocks.PURPLE_STAINED_GLASS, g -> {
            List<BlockPos> l = new ArrayList<>();
            boolean eje = g.azar.nextBoolean();
            int r = (int) g.zona;
            for (int i = -r; i <= r; i++)
                for (int y = 58; y <= 80; y++) {
                    BlockPos pos = eje ? new BlockPos(i, y, 0) : new BlockPos(0, y, i);
                    if (Math.hypot(pos.getX(), pos.getZ()) <= g.zona && g.mundo().getBlockState(pos).isAir()) l.add(pos);
                }
            return l;
        });

        // ---------- Más locuras ----------
        uno("vida_cruzada", "VIDA CRUZADA", "Cambian las vidas", "§c", g -> {
            List<ServerPlayerEntity> l = g.jugadoresVivos();
            if (l.size() < 2) return;
            List<Float> vidas = l.stream().map(p -> p.getHealth() / p.getMaxHealth()).toList();
            for (int i = 0; i < l.size(); i++)
                l.get(i).setHealth(Math.max(1f, l.get(i).getMaxHealth() * vidas.get((i + 1) % l.size())));
        });
        uno("arqueros", "ARQUEROS", "Un arco y flechas para cada uno", "§e", g -> {
            for (ServerPlayerEntity p : g.jugadoresVivos()) {
                p.getInventory().offerOrDrop(new ItemStack(Items.BOW));
                p.getInventory().offerOrDrop(new ItemStack(Items.ARROW, 24));
            }
        });
        uno("diamante", "PIEL DE DIAMANTE", "Pechera de diamante para todos", "§b", g -> {
            for (ServerPlayerEntity p : g.jugadoresVivos())
                p.equipStack(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        });
        uno("torre_suerte", "TORRE DE LA SUERTE", "Sube por el botín", "§6", g -> {
            BlockPos base = superficie(g, 0.55);
            for (int y = 0; y < 16; y++) {
                g.mundo().setBlockState(base.up(y), Blocks.STONE_BRICKS.getDefaultState());
                if (y > 0) g.mundo().setBlockState(base.up(y).south(),
                        Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, Direction.SOUTH));
            }
            g.mundo().setBlockState(base.up(16), Blocks.GOLD_BLOCK.getDefaultState());
            g.mundo().setBlockState(base.up(17), Blocks.CHEST.getDefaultState());
            g.llenar(base.up(17), true);
            g.anunciar("§6Torre dorada en §e" + base.getX() + ", " + base.getZ());
        });
        uno("isla", "ISLA FLOTANTE", "Botín en el cielo", "§a", g -> {
            BlockPos c = new BlockPos(g.azar.nextInt(21) - 10, 96, g.azar.nextInt(21) - 10);
            for (int x = -4; x <= 4; x++)
                for (int z = -4; z <= 4; z++)
                    if (Math.hypot(x, z) <= 4.3) {
                        g.mundo().setBlockState(c.add(x, 0, z), Blocks.GRASS_BLOCK.getDefaultState());
                        g.mundo().setBlockState(c.add(x, -1, z), Blocks.DIRT.getDefaultState());
                    }
            g.mundo().setBlockState(c.up(), Blocks.CHEST.getDefaultState());
            g.llenar(c.up(), true);
            g.mundo().setBlockState(c.add(0, 2, 0), Blocks.LANTERN.getDefaultState());
            for (int i = 0; i < 6; i++)
                g.mundo().setBlockState(c.add(3, 1 + i, 0), Blocks.SLIME_BLOCK.getDefaultState());
            g.anunciar("§aIsla flotante en §e" + c.getX() + ", " + c.getY() + ", " + c.getZ()
                    + " §7(usa impulso o perlas)");
        });
    }

    // ---------------- Ayudas ----------------

    private static void uno(String id, String n, String d, String color, Consumer<Partida> accion) {
        LISTA.add(new Evento(id, n, d, color, 0, accion, g -> {}));
    }

    private static void atributo(String id, String n, String d, String color,
                                 RegistryEntry<EntityAttribute> atributo, double valor, int segundos) {
        LISTA.add(new Evento(id, n, d, color, segundos, g -> {
            for (ServerPlayerEntity p : g.jugadoresVivos()) {
                var inst = p.getAttributeInstance(atributo);
                if (inst == null) continue;
                float proporcion = p.getHealth() / p.getMaxHealth();
                inst.setBaseValue(valor);
                p.setHealth(p.getMaxHealth() * proporcion);
            }
        }, g -> {
            for (ServerPlayerEntity p : g.jugadoresVivos()) {
                var inst = p.getAttributeInstance(atributo);
                if (inst == null) continue;
                float proporcion = p.getHealth() / p.getMaxHealth();
                inst.setBaseValue(atributo.value().getDefaultValue());
                p.setHealth(p.getMaxHealth() * proporcion);
            }
        }));
    }

    private static void efecto(String id, String n, String d, String color,
                               RegistryEntry<StatusEffect> efecto, int segundos, int nivel) {
        uno(id, n, d, color, g -> {
            for (ServerPlayerEntity p : g.jugadoresVivos())
                p.addStatusEffect(new StatusEffectInstance(efecto, segundos * 20, nivel));
        });
    }


    private static void temporal(String id, String n, String d, String color, int segundos, Block bloque,
                                 Function<Partida, List<BlockPos>> donde) {
        Map<BlockPos, BlockState> originales = new HashMap<>();
        LISTA.add(new Evento(id, n, d, color, segundos, g -> {
            for (BlockPos pos : donde.apply(g)) {
                originales.putIfAbsent(pos, g.mundo().getBlockState(pos));
                g.mundo().setBlockState(pos, bloque.getDefaultState());
            }
        }, g -> {
            for (Map.Entry<BlockPos, BlockState> e : originales.entrySet())
                if (g.mundo().getBlockState(e.getKey()).isOf(bloque)) g.mundo().setBlockState(e.getKey(), e.getValue());
            originales.clear();
        }));
    }

    /** Suelo firme bajo cada jugador vivo, en un radio. */
    private static List<BlockPos> suelos(Partida g, int radio) {
        List<BlockPos> l = new ArrayList<>();
        for (ServerPlayerEntity p : g.jugadoresVivos())
            for (int dx = -radio; dx <= radio; dx++)
                for (int dz = -radio; dz <= radio; dz++) {
                    if (dx * dx + dz * dz > radio * radio) continue;
                    for (int k = 0; k < 4; k++) {
                        BlockPos b = p.getBlockPos().add(dx, -1 - k, dz);
                        var estado = g.mundo().getBlockState(b);
                        if (estado.isAir()) continue;
                        if (g.mundo().getBlockEntity(b) == null && estado.getFluidState().isEmpty() && !l.contains(b)) l.add(b);
                        break;
                    }
                }
        return l;
    }

    /** Punto del suelo a una fracción del radio actual de la zona, en una dirección al azar. */
    private static BlockPos superficie(Partida g, double fraccion) {
        double a = g.azar.nextDouble() * Math.PI * 2, d = Math.max(4, g.zona * fraccion * g.azar.nextDouble());
        BlockPos pos = new BlockPos((int) (Math.cos(a) * d), 110, (int) (Math.sin(a) * d));
        while (pos.getY() > 50 && g.mundo().getBlockState(pos.down()).isAir()) pos = pos.down();
        return pos;
    }

    public static void restaurarAtributos(ServerPlayerEntity p) {
        for (var a : List.of(EntityAttributes.GENERIC_SCALE, EntityAttributes.GENERIC_GRAVITY,
                EntityAttributes.GENERIC_MAX_HEALTH, EntityAttributes.GENERIC_JUMP_STRENGTH,
                EntityAttributes.PLAYER_ENTITY_INTERACTION_RANGE)) {
            var inst = p.getAttributeInstance(a);
            if (inst != null) inst.setBaseValue(a.value().getDefaultValue());
        }
        var velocidad = p.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
        if (velocidad != null) velocidad.setBaseValue(0.1);
    }

    private static void empujar(ServerPlayerEntity p, double x, double y, double z) {
        p.addVelocity(x, y, z);
        p.velocityModified = true;
    }

    private static void lluvia(Partida g, int cantidad, Supplier<ItemStack> que) {
        List<ServerPlayerEntity> l = g.jugadoresVivos();
        for (int i = 0; i < cantidad; i++) {
            double x, z;
            if (!l.isEmpty() && i % 2 == 0) { // la mitad cae cerca de alguien
                ServerPlayerEntity p = l.get(g.azar.nextInt(l.size()));
                x = p.getX() + g.azar.nextInt(17) - 8;
                z = p.getZ() + g.azar.nextInt(17) - 8;
            } else {
                double a = g.azar.nextDouble() * Math.PI * 2, d = Math.sqrt(g.azar.nextDouble()) * g.zona;
                x = Math.cos(a) * d;
                z = Math.sin(a) * d;
            }
            ItemEntity item = new ItemEntity(g.mundo(), x, 90 + g.azar.nextInt(12), z, que.get());
            item.setVelocity(0, 0, 0);
            item.setGlowing(true);
            item.setToDefaultPickupDelay();
            g.mundo().spawnEntity(item);
        }
    }

    private interface EnPunto {
        void hacer(ServerPlayerEntity p, BlockPos pos);
    }

    private static void cerca(Partida g, int porJugador, int dispersion, EnPunto accion) {
        for (ServerPlayerEntity p : g.jugadoresVivos())
            for (int i = 0; i < porJugador; i++)
                accion.hacer(p, p.getBlockPos().add(g.azar.nextInt(dispersion * 2 + 1) - dispersion, 0,
                        g.azar.nextInt(dispersion * 2 + 1) - dispersion));
    }

    private static void mobs(Partida g, EntityType<? extends MobEntity> tipo, int porJugador) {
        cerca(g, porJugador, 6, (p, pos) -> {
            MobEntity mob = tipo.spawn(g.mundo(), pos.up(2), SpawnReason.EVENT);
            if (mob != null) mob.setTarget(p);
        });
    }

    public static Evento azar(Random r) {
        return LISTA.get(r.nextInt(LISTA.size()));
    }

    public static Evento porId(String id) {
        return LISTA.stream().filter(e -> e.id().equals(id)).findFirst().orElse(null);
    }

    public static List<String> ids() {
        return LISTA.stream().map(Evento::id).toList();
    }
}
