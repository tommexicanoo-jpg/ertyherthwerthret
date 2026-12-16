package com.arenapvp;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.AttributeModifierSlot;
import net.minecraft.component.type.AttributeModifiersComponent;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public class Armas {
    private static final Random AZAR = new Random();

    private record Arma(String id, Item item, String nombre, String lore, Formatting color,
                        double dano, double velocidad, Object... encantamientos) {}

    // Para añadir un arma, copia una línea. Encantamientos en pares: (cuál, nivel)
    private static final List<Arma> LISTA = List.of(
            new Arma("vela", Items.CANDLE, "Vela del Juicio", "Ilumina... y remata", Formatting.GOLD, 3, -2.4,
                    Enchantments.SHARPNESS, 5, Enchantments.FIRE_ASPECT, 1),
            new Arma("pan", Items.BREAD, "Pan de Hace Tres Semanas", "Duro como piedra", Formatting.YELLOW, 6, -2.6,
                    Enchantments.KNOCKBACK, 1),
            new Arma("pollo", Items.COOKED_CHICKEN, "Pollo de Hule", "¡CUAC! Sales volando", Formatting.RED, 2, -2.0,
                    Enchantments.KNOCKBACK, 4),
            new Arma("zanahoria", Items.CARROT, "Zanahoria Ninja", "Pega rapidísimo", Formatting.GOLD, 3, -0.5,
                    Enchantments.SHARPNESS, 1),
            new Arma("amapola", Items.POPPY, "Flor Tóxica", "Envenena", Formatting.DARK_GREEN, 4, -2.0),
            new Arma("hueso", Items.BONE, "Hueso del Abuelo", "Te pone lento", Formatting.WHITE, 6, -2.4),
            new Arma("bambu", Items.BAMBOO, "Lanza de Bambú", "Alcance extra", Formatting.GREEN, 5, -2.6),
            new Arma("pez", Items.COD, "Pez Abofeteador", "Huele fatal", Formatting.AQUA, 4, -1.8,
                    Enchantments.KNOCKBACK, 2),
            new Arma("pluma", Items.FEATHER, "Pluma Cosquillas", "Hace levitar", Formatting.LIGHT_PURPLE, 3, -1.5),
            new Arma("tinta", Items.INK_SAC, "Calcetín de Tinta", "Ciega", Formatting.DARK_GRAY, 4, -2.0),
            new Arma("blaze", Items.BLAZE_ROD, "Churro Infernal", "Recién frito", Formatting.GOLD, 5, -2.4,
                    Enchantments.FIRE_ASPECT, 2),
            new Arma("palo", Items.STICK, "El Palo", "Solo un palo. ¿O no?", Formatting.DARK_PURPLE, 8, -3.0,
                    Enchantments.KNOCKBACK, 2),
            new Arma("arco", Items.BOW, "Arco del Caos", "Empuja lejos", Formatting.RED, 0, 0,
                    Enchantments.POWER, 2, Enchantments.PUNCH, 2, Enchantments.INFINITY, 1),
            new Arma("ballesta", Items.CROSSBOW, "Ballesta Triple", "Tres por uno", Formatting.BLUE, 0, 0,
                    Enchantments.MULTISHOT, 1, Enchantments.QUICK_CHARGE, 2),
            new Arma("mazo", Items.MACE, "Martillo del Cielo", "Cae desde arriba", Formatting.DARK_RED, 6, -3.2,
                    Enchantments.DENSITY, 2),
            // --- A distancia ---
            new Arma("sniper", Items.SPYGLASS, "Catalejo Sniper", "Clic derecho: disparo de largo alcance", Formatting.AQUA, 0, 0),
            new Arma("escopeta", Items.GUNPOWDER, "Escopeta de Pólvora", "Clic derecho: 6 perdigones", Formatting.GOLD, 0, 0),
            new Arma("laser", Items.AMETHYST_SHARD, "Cristal Láser", "Clic derecho: ráfaga láser", Formatting.LIGHT_PURPLE, 0, 0),
            new Arma("zeus", Items.LIGHTNING_ROD, "Vara de Zeus", "Clic derecho: un rayo donde miras", Formatting.YELLOW, 0, 0),
            new Arma("tridente", Items.TRIDENT, "Lanza Boomerang", "Lánzala, vuelve sola", Formatting.DARK_AQUA, 0, 0,
                    Enchantments.LOYALTY, 3),
            new Arma("arcofuego", Items.BOW, "Arco Ígneo", "Flechas en llamas", Formatting.RED, 0, 0,
                    Enchantments.FLAME, 1, Enchantments.INFINITY, 1),
            new Arma("perforadora", Items.CROSSBOW, "Ballesta Perforadora", "Atraviesa a todos", Formatting.DARK_GRAY, 0, 0,
                    Enchantments.PIERCING, 4, Enchantments.QUICK_CHARGE, 1)
    );

    // ---------------- Objetos de movimiento ----------------

    private record Util(String id, Item item, String nombre, String lore, Formatting color) {}

    private static final List<Util> UTILES = List.of(
            new Util("impulso", Items.SLIME_BALL, "Granada de Impulso", "Clic derecho: sales disparado hacia donde miras", Formatting.GREEN),
            new Util("turbo", Items.RABBIT_FOOT, "Pata Turbo", "Velocidad y salto por 10 s", Formatting.AQUA),
            new Util("planeador", Items.PHANTOM_MEMBRANE, "Planeador Fantasma", "Al cielo y caída suave", Formatting.LIGHT_PURPLE)
    );

    public static ItemStack movimiento() {
        Util u = UTILES.get(AZAR.nextInt(UTILES.size()));
        ItemStack s = new ItemStack(u.item(), 1 + AZAR.nextInt(3));
        s.set(DataComponentTypes.CUSTOM_NAME, Text.literal("➤ " + u.nombre()).formatted(u.color(), Formatting.BOLD));
        s.set(DataComponentTypes.LORE, new LoreComponent(List.of(Text.literal(u.lore()).formatted(Formatting.GRAY))));
        NbtCompound nbt = new NbtCompound();
        nbt.putString("arena_arma", u.id());
        s.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(nbt));
        return s;
    }

    private static void sonido(ServerWorld w, ServerPlayerEntity p, SoundEvent e, float tono) {
        w.playSound(null, p.getBlockPos(), e, SoundCategory.PLAYERS, 1f, tono);
    }

    private static double largo(ServerPlayerEntity p, Vec3d ojo, Vec3d dir, double alcance) {
        Vec3d fin = ojo.add(dir.multiply(alcance));
        BlockHitResult r = p.getServerWorld().raycast(new RaycastContext(ojo, fin,
                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, p));
        return r.getType() == HitResult.Type.MISS ? alcance : r.getPos().distanceTo(ojo);
    }

    private static ServerPlayerEntity primero(ServerPlayerEntity p, Partida g, Vec3d ojo, Vec3d dir, double max, double margen) {
        ServerPlayerEntity mejor = null;
        double mt = max;
        for (ServerPlayerEntity v : g.jugadoresVivos()) {
            if (v == p) continue;
            Vec3d rel = v.getPos().add(0, v.getHeight() / 2, 0).subtract(ojo);
            double t = rel.dotProduct(dir);
            if (t < 0 || t > mt) continue;
            double lado = rel.subtract(dir.multiply(t)).length();
            if (lado <= v.getHeight() * 0.4 + margen) {
                mejor = v;
                mt = t;
            }
        }
        return mejor;
    }

    private static void estela(ServerWorld w, Vec3d ojo, Vec3d dir, double largo, ParticleEffect tipo, double paso) {
        for (double t = 1; t < largo; t += paso) {
            Vec3d q = ojo.add(dir.multiply(t));
            w.spawnParticles(tipo, q.x, q.y - 0.1, q.z, 1, 0, 0, 0, 0);
        }
    }

    private static void herir(ServerPlayerEntity atacante, ServerPlayerEntity v, float dano) {
        v.damage(atacante.getServerWorld().getDamageSources().playerAttack(atacante), dano);
    }

    /** Clic derecho con un arma especial o un objeto de movimiento. Devuelve true si lo gestionó. */
    public static boolean usar(ServerPlayerEntity p, Partida g) {
        ItemStack s = p.getMainHandStack();
        String id = id(s);
        if (!List.of("sniper", "escopeta", "laser", "zeus", "impulso", "turbo", "planeador").contains(id)) return false;
        var enfriamiento = p.getItemCooldownManager();
        if (enfriamiento.isCoolingDown(s.getItem())) return true;
        ServerWorld w = p.getServerWorld();
        Vec3d ojo = p.getEyePos();
        Vec3d dir = p.getRotationVec(1f);

        switch (id) {
            case "sniper" -> {
                enfriamiento.set(s.getItem(), 45);
                double max = largo(p, ojo, dir, 90);
                estela(w, ojo, dir, max, ParticleTypes.CRIT, 1.5);
                ServerPlayerEntity v = primero(p, g, ojo, dir, max, 0.1);
                if (v != null) herir(p, v, 11f);
                sonido(w, p, SoundEvents.ENTITY_FIREWORK_ROCKET_BLAST, 0.6f);
            }
            case "escopeta" -> {
                enfriamiento.set(s.getItem(), 28);
                Map<ServerPlayerEntity, Integer> aciertos = new HashMap<>();
                for (int i = 0; i < 6; i++) {
                    Vec3d d = dir.add((AZAR.nextDouble() - 0.5) * 0.25, (AZAR.nextDouble() - 0.5) * 0.25,
                            (AZAR.nextDouble() - 0.5) * 0.25).normalize();
                    double max = largo(p, ojo, d, 14);
                    estela(w, ojo, d, max, ParticleTypes.SMOKE, 2);
                    ServerPlayerEntity v = primero(p, g, ojo, d, max, 0.15);
                    if (v != null) aciertos.merge(v, 1, Integer::sum);
                }
                aciertos.forEach((v, n) -> herir(p, v, 2.2f * n));
                sonido(w, p, SoundEvents.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 0.8f);
            }
            case "laser" -> {
                enfriamiento.set(s.getItem(), 7);
                double max = largo(p, ojo, dir, 45);
                estela(w, ojo, dir, max, ParticleTypes.END_ROD, 1.0);
                ServerPlayerEntity v = primero(p, g, ojo, dir, max, 0.2);
                if (v != null) herir(p, v, 3.5f);
                sonido(w, p, SoundEvents.ENTITY_ARROW_SHOOT, 2f);
            }
            case "zeus" -> {
                enfriamiento.set(s.getItem(), 110);
                double max = largo(p, ojo, dir, 60);
                Vec3d punto = ojo.add(dir.multiply(max));
                LightningEntity rayo = EntityType.LIGHTNING_BOLT.create(w);
                if (rayo != null) {
                    rayo.setCosmetic(true);
                    rayo.refreshPositionAfterTeleport(punto);
                    w.spawnEntity(rayo);
                }
                for (ServerPlayerEntity v : g.jugadoresVivos()) {
                    if (v == p || v.getPos().distanceTo(punto) > 3.5) continue;
                    herir(p, v, 9f);
                    v.addVelocity(0, 0.7, 0);
                    v.velocityModified = true;
                }
            }
            case "impulso" -> {
                enfriamiento.set(s.getItem(), 20);
                s.decrement(1);
                p.setVelocity(dir.x * 1.6, dir.y * 1.0 + 0.5, dir.z * 1.6);
                p.velocityModified = true;
                p.fallDistance = 0;
                w.spawnParticles(ParticleTypes.CLOUD, p.getX(), p.getY(), p.getZ(), 25, 0.4, 0.1, 0.4, 0.1);
                for (ServerPlayerEntity v : g.jugadoresVivos()) {
                    if (v == p || v.distanceTo(p) > 4) continue;
                    Vec3d lejos = v.getPos().subtract(p.getPos()).normalize();
                    v.addVelocity(lejos.x * 1.1, 0.6, lejos.z * 1.1);
                    v.velocityModified = true;
                }
                sonido(w, p, SoundEvents.ENTITY_FIREWORK_ROCKET_LAUNCH, 1f);
            }
            case "turbo" -> {
                enfriamiento.set(s.getItem(), 20);
                s.decrement(1);
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 200, 2));
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.JUMP_BOOST, 200, 2));
                w.spawnParticles(ParticleTypes.HAPPY_VILLAGER, p.getX(), p.getY() + 1, p.getZ(), 15, 0.4, 0.5, 0.4, 0.1);
            }
            default -> { // planeador
                enfriamiento.set(s.getItem(), 20);
                s.decrement(1);
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 280, 0));
                p.setVelocity(dir.x * 0.6, 1.3, dir.z * 0.6);
                p.velocityModified = true;
                p.fallDistance = 0;
                w.spawnParticles(ParticleTypes.CLOUD, p.getX(), p.getY(), p.getZ(), 20, 0.4, 0.1, 0.4, 0.05);
            }
        }
        return true;
    }

    @SuppressWarnings("unchecked")
    public static ItemStack arma(ServerWorld mundo) {
        Arma a = LISTA.get(AZAR.nextInt(LISTA.size()));
        ItemStack s = new ItemStack(a.item());
        s.set(DataComponentTypes.MAX_STACK_SIZE, 1);
        s.set(DataComponentTypes.CUSTOM_NAME, Text.literal("✦ " + a.nombre()).formatted(a.color(), Formatting.BOLD));
        s.set(DataComponentTypes.LORE, new LoreComponent(List.of(Text.literal(a.lore()).formatted(Formatting.GRAY))));
        NbtCompound nbt = new NbtCompound();
        nbt.putString("arena_arma", a.id());
        s.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(nbt));

        if (a.dano() > 0 && !a.id().equals("mazo")) {
            AttributeModifiersComponent.Builder b = AttributeModifiersComponent.builder()
                    .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, mod("dano", a.dano()), AttributeModifierSlot.MAINHAND)
                    .add(EntityAttributes.GENERIC_ATTACK_SPEED, mod("velocidad", a.velocidad()), AttributeModifierSlot.MAINHAND);
            if (a.id().equals("bambu"))
                b.add(EntityAttributes.PLAYER_ENTITY_INTERACTION_RANGE, mod("alcance", 2), AttributeModifierSlot.MAINHAND);
            s.set(DataComponentTypes.ATTRIBUTE_MODIFIERS, b.build());
        }
        Object[] e = a.encantamientos();
        for (int i = 0; i < e.length; i += 2) {
            RegistryEntry<Enchantment> entrada = mundo.getRegistryManager().get(RegistryKeys.ENCHANTMENT)
                    .getEntry((RegistryKey<Enchantment>) e[i]).orElseThrow();
            s.addEnchantment(entrada, (Integer) e[i + 1]);
        }
        return s;
    }

    private static EntityAttributeModifier mod(String nombre, double valor) {
        return new EntityAttributeModifier(Identifier.of(ArenaPvp.ID, nombre), valor, EntityAttributeModifier.Operation.ADD_VALUE);
    }

    public static String id(ItemStack s) {
        return s.getOrDefault(DataComponentTypes.CUSTOM_DATA, NbtComponent.DEFAULT).copyNbt().getString("arena_arma");
    }

    public static void alGolpear(ServerPlayerEntity atacante, ServerPlayerEntity victima) {
        switch (id(atacante.getMainHandStack())) {
            case "amapola" -> efecto(victima, StatusEffects.POISON, 4, 0);
            case "hueso" -> efecto(victima, StatusEffects.SLOWNESS, 3, 1);
            case "pluma" -> efecto(victima, StatusEffects.LEVITATION, 2, 1);
            case "tinta" -> efecto(victima, StatusEffects.BLINDNESS, 3, 0);
            default -> {}
        }
    }

    private static void efecto(ServerPlayerEntity p, RegistryEntry<StatusEffect> efecto, int segundos, int nivel) {
        p.addStatusEffect(new StatusEffectInstance(efecto, segundos * 20, nivel));
    }

    public static ItemStack comida() {
        Item[] opciones = {Items.COOKED_BEEF, Items.GOLDEN_CARROT, Items.PUMPKIN_PIE, Items.GOLDEN_APPLE};
        int i = AZAR.nextInt(10) == 0 ? 3 : AZAR.nextInt(3);
        return new ItemStack(opciones[i], i == 3 ? 1 : 2 + AZAR.nextInt(3));
    }

    public static ItemStack objeto() {
        return switch (AZAR.nextInt(12)) {
            case 0 -> new ItemStack(Items.ARROW, 8);
            case 1 -> new ItemStack(Items.COBWEB, 3);
            case 2 -> new ItemStack(Items.ENDER_PEARL, 2);
            case 3 -> new ItemStack(Items.WIND_CHARGE, 6);
            case 4 -> new ItemStack(Items.OAK_PLANKS, 24);
            case 5 -> new ItemStack(Items.SHIELD);
            case 8, 9, 10 -> movimiento();
            case 11 -> new ItemStack(Items.WIND_CHARGE, 8);
            case 6 -> new ItemStack(Items.WATER_BUCKET);
            default -> new ItemStack(Items.SNOWBALL, 16);
        };
    }

    public static ItemStack botin(ServerWorld mundo) {
        int n = AZAR.nextInt(10);
        return n < 4 ? arma(mundo) : n < 6 ? comida() : objeto();
    }

    public static ItemStack legendario(ServerWorld mundo) {
        Item[] opciones = {Items.DIAMOND_SWORD, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_HELMET,
                Items.ENCHANTED_GOLDEN_APPLE, Items.DIAMOND_AXE};
        return AZAR.nextBoolean() ? arma(mundo) : new ItemStack(opciones[AZAR.nextInt(opciones.length)]);
    }
}
