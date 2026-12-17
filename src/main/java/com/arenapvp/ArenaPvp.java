package com.arenapvp;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public class ArenaPvp implements ModInitializer {
    public static final String ID = "arenapvp";
    private static Partida partida;

    @Override
    public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> partida = new Partida(server));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (partida != null) partida.apagar();
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> partida = null);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (partida != null) partida.tick();
        });

        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (partida != null && entity instanceof ServerPlayerEntity p && partida.participa(p)) {
                partida.eliminar(p, source.getAttacker() instanceof ServerPlayerEntity a ? a : null);
                return false;
            }
            return !(partida != null && entity instanceof ServerPlayerEntity g && partida.salvarEnFinal(g));
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                server.execute(() -> { if (partida != null) partida.alEntrar(handler.getPlayer()); }));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            if (partida != null) partida.alSalir(handler.getPlayer());
        });

        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (partida != null && player instanceof ServerPlayerEntity a && entity instanceof ServerPlayerEntity v
                    && partida.participa(a) && partida.participa(v)
                    && a.getAttackCooldownProgress(0.5f) > 0.8f) {
                Armas.alGolpear(a, v);
            }
            return ActionResult.PASS;
        });

        // Las armas que son bloques (vela, flor, bambú...) no se pueden colocar
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (Armas.id(player.getStackInHand(hand)).isEmpty()) return ActionResult.PASS;
            if (hand == Hand.MAIN_HAND) usarArma(player);
            return ActionResult.FAIL;
        });

        // Armas a distancia y objetos de movimiento (clic derecho en el aire)
        UseItemCallback.EVENT.register((player, world, hand) -> {
            ItemStack stack = player.getStackInHand(hand);
            if (hand == Hand.MAIN_HAND && !Armas.id(stack).isEmpty() && usarArma(player))
                return TypedActionResult.success(stack);
            return TypedActionResult.pass(stack);
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> dispatcher.register(literal("arena")
                .then(literal("unirse").executes(c -> {
                    partida.unirse(c.getSource().getPlayerOrThrow());
                    return 1;
                }))
                .then(literal("lobby").executes(c -> {
                    partida.lobby(c.getSource().getPlayerOrThrow());
                    return 1;
                }))
                .then(literal("ranking").executes(c -> {
                    for (String linea : partida.ranking())
                        c.getSource().sendFeedback(() -> Text.literal(linea), false);
                    return 1;
                }))
                .then(literal("salir").executes(c -> {
                    partida.salir(c.getSource().getPlayerOrThrow());
                    return 1;
                }))
                .then(literal("generar").requires(ArenaPvp::admin)
                        .executes(c -> responder(c.getSource(), partida.generar(150)))
                        .then(argument("radio", IntegerArgumentType.integer(40, 250))
                                .executes(c -> responder(c.getSource(),
                                        partida.generar(IntegerArgumentType.getInteger(c, "radio"))))))
                .then(literal("islas").requires(ArenaPvp::admin)
                        .executes(c -> responder(c.getSource(), partida.generarIslas(75)))
                        .then(argument("radio", IntegerArgumentType.integer(40, 75))
                                .executes(c -> responder(c.getSource(),
                                        partida.generarIslas(IntegerArgumentType.getInteger(c, "radio"))))))
                .then(literal("bandera").requires(ArenaPvp::admin)
                        .executes(c -> responder(c.getSource(), partida.generarBandera(100)))
                        .then(argument("radio", IntegerArgumentType.integer(60, 130))
                                .executes(c -> responder(c.getSource(),
                                        partida.generarBandera(IntegerArgumentType.getInteger(c, "radio"))))))
                .then(literal("auto").requires(ArenaPvp::admin)
                        .then(literal("on").executes(c -> responder(c.getSource(), partida.auto(true))))
                        .then(literal("off").executes(c -> responder(c.getSource(), partida.auto(false)))))
                .then(literal("iniciar").requires(ArenaPvp::admin)
                        .executes(c -> responder(c.getSource(), partida.iniciar())))
                .then(literal("terminar").requires(ArenaPvp::admin)
                        .executes(c -> responder(c.getSource(), partida.forzarFin())))
                .then(literal("borrar").requires(ArenaPvp::admin)
                        .executes(c -> responder(c.getSource(), partida.borrar())))
                .then(literal("evento").requires(ArenaPvp::admin)
                        .executes(c -> responder(c.getSource(), partida.evento("")))
                        .then(argument("id", StringArgumentType.word())
                                .suggests((c, b) -> CommandSource.suggestMatching(Eventos.ids(), b))
                                .executes(c -> responder(c.getSource(),
                                        partida.evento(StringArgumentType.getString(c, "id"))))))));
    }

    private static boolean usarArma(PlayerEntity player) {
        return partida != null && player instanceof ServerPlayerEntity sp && partida.participa(sp) && Armas.usar(sp, partida);
    }

    private static boolean admin(ServerCommandSource s) {
        return s.hasPermissionLevel(2);
    }

    private static int responder(ServerCommandSource s, String mensaje) {
        s.sendFeedback(() -> Text.literal("§6[Arena] §f" + mensaje), false);
        return 1;
    }
}
