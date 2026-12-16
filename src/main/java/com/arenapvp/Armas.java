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
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.List;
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
                    Enchantments.DENSITY, 2)
    );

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
        return switch (AZAR.nextInt(8)) {
            case 0 -> new ItemStack(Items.ARROW, 8);
            case 1 -> new ItemStack(Items.COBWEB, 3);
            case 2 -> new ItemStack(Items.ENDER_PEARL, 2);
            case 3 -> new ItemStack(Items.WIND_CHARGE, 6);
            case 4 -> new ItemStack(Items.OAK_PLANKS, 24);
            case 5 -> new ItemStack(Items.SHIELD);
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
