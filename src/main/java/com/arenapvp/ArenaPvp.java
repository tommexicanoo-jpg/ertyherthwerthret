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
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;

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
        UseBlockCallback.EVENT.register((player, world, hand, hit) ->
                Armas.id(player.getStackInHand(hand)).isEmpty() ? ActionResult.PASS : ActionResult.FAIL);

        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> dispatcher.register(literal("arena")
                .then(literal("unirse").executes(c -> {
                    partida.unirse(c.getSource().getPlayerOrThrow());
                    return 1;
                }))
                .then(literal("salir").executes(c -> {
                    partida.salir(c.getSource().getPlayerOrThrow());
                    return 1;
                }))
                .then(literal("generar").requires(ArenaPvp::admin)
                        .executes(c -> responder(c.getSource(), partida.generar(60)))
                        .then(argument("radio", IntegerArgumentType.integer(40, 100))
                                .executes(c -> responder(c.getSource(),
                                        partida.generar(IntegerArgumentType.getInteger(c, "radio"))))))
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

    private static boolean admin(ServerCommandSource s) {
        return s.hasPermissionLevel(2);
    }

    private static int responder(ServerCommandSource s, String mensaje) {
        s.sendFeedback(() -> Text.literal("§6[Arena] §f" + mensaje), false);
        return 1;
    }
}
