package com.arenapvp;

import net.minecraft.block.Blocks;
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

    public static void restaurarAtributos(ServerPlayerEntity p) {
        for (var a : List.of(EntityAttributes.GENERIC_SCALE, EntityAttributes.GENERIC_GRAVITY,
                EntityAttributes.GENERIC_MAX_HEALTH)) {
            var inst = p.getAttributeInstance(a);
            if (inst != null) inst.setBaseValue(a.value().getDefaultValue());
        }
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
