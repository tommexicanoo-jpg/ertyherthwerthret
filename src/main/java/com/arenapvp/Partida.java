package com.arenapvp;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.scoreboard.ScoreAccess;
import net.minecraft.scoreboard.ScoreHolder;
import net.minecraft.scoreboard.ScoreboardCriterion;
import net.minecraft.scoreboard.ScoreboardDisplaySlot;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.number.BlankNumberFormat;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;

import java.io.IOException;
import java.nio.file.Files;
import java.util.*;

public class Partida {
    public enum Estado { VACIA, GENERANDO, LISTA, CUENTA, PELEA, FINAL, BORRANDO }

    private static final RegistryKey<World> MUNDO =
            RegistryKey.of(RegistryKeys.WORLD, Identifier.of(ArenaPvp.ID, "arena"));
    private static final int FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE | Block.SKIP_DROPS;
    private static final int SEG = 20;

    public final MinecraftServer server;
    public final Random azar = new Random();
    public final Set<UUID> vivos = new LinkedHashSet<>();
    private final Set<UUID> inscritos = new LinkedHashSet<>();
    private final Set<UUID> peleadores = new LinkedHashSet<>(); // todos los de esta partida
    private final Map<UUID, Integer> bajas = new HashMap<>();
    private final List<Activo> activos = new ArrayList<>();

    private record Activo(Eventos.Evento evento, int fin) {}

    private Estado estado = Estado.VACIA;
    public Arena arena;
    private Iterator<Map.Entry<BlockPos, BlockState>> construccion;
    private int bx, by, bz, ticks, proximoEvento, iniciales;
    public double zona;

    private final ServerBossBar barra = new ServerBossBar(Text.literal("Arena"), BossBar.Color.RED, BossBar.Style.NOTCHED_10);
    private final ServerBossBar barraEvento = new ServerBossBar(Text.literal("Evento"), BossBar.Color.PURPLE, BossBar.Style.PROGRESS);
    private ScoreboardObjective tabla, tablaAnterior, tablaLobby, tablaAnteriorLobby;

    public static final int LOBBY_Y = 200;
    public Estadisticas stats;
    private long proxSemilla;
    private int temaActual = -1;
    private boolean proxIslas, auto = true;
    private int ultimoRadio = 60, autoTicks = -1;

    public Partida(MinecraftServer server) {
        this.server = server;
        try { // recuperar una arena que quedó construida antes de reiniciar
            var archivo = Respaldo.carpeta(server).resolve("arena.dat");
            if (Files.exists(archivo)) {
                NbtCompound n = NbtIo.readCompressed(archivo, NbtSizeTracker.ofUnlimitedBytes());
                arena = new Arena(n.getInt("radio"), n.getLong("semilla"), n.getBoolean("islas"));
                ultimoRadio = n.getInt("radio");
                estado = Estado.LISTA;
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
        stats = new Estadisticas(server);
        if (arena != null) temaActual = Arena.indiceTema(arena.semilla);
        elegirProxima();
        calcularParkour();
        construirLobby();
        if (auto && arena == null && mundo() != null) generar(ultimoRadio);
    }

    private void elegirProxima() {
        long semilla;
        do {
            semilla = azar.nextLong();
        } while (Arena.TOTAL_TEMAS > 1 && Arena.indiceTema(semilla) == temaActual);
        proxSemilla = semilla;
        proxIslas = azar.nextInt(4) == 0;
    }

    private String nombreProx() {
        return (proxIslas ? "Islas PvP · " : "") + Arena.nombreTema(proxSemilla);
    }

    public ServerWorld mundo() {
        return server.getWorld(MUNDO);
    }

    // ---------------- Comandos ----------------

    public String generar(int radio) {
        return generar(radio, proxIslas);
    }

    public String generarIslas(int radio) {
        return generar(radio, true);
    }

    public String generar(int radio, boolean islas) {
        if (mundo() == null) return "No existe la dimensión de la arena. Revisa que el mod cargó bien.";
        if (estado != Estado.VACIA) return "Ya hay una arena (estado: " + estado + "). Usa /arena borrar primero.";
        arena = new Arena(radio, proxSemilla, islas);
        ultimoRadio = radio;
        temaActual = Arena.indiceTema(proxSemilla);
        elegirProxima();
        construccion = arena.bloques.entrySet().iterator();
        estado = Estado.GENERANDO;
        try {
            NbtCompound n = new NbtCompound();
            n.putInt("radio", radio);
            n.putLong("semilla", arena.semilla);
            n.putBoolean("islas", islas);
            NbtIo.writeCompressed(n, Respaldo.carpeta(server).resolve("arena.dat"));
        } catch (IOException e) {
            e.printStackTrace();
        }
        return "Generando \"" + arena.nombre + "\" (radio " + radio + ")...";
    }

    public void unirse(ServerPlayerEntity p) {
        if (participa(p)) return;
        inscritos.add(p.getUuid());
        anunciar("§a" + p.getName().getString() + " §fse apuntó a la arena (§e" + inscritos.size() + "§f)");
        if (!estaEnLobby(p) && !(estado == Estado.CUENTA || estado == Estado.PELEA)) irAlLobby(p);
    }

    public void lobby(ServerPlayerEntity p) {
        if (participa(p)) {
            p.sendMessage(Text.literal("§6[Arena] §fEstás en plena pelea."), false);
            return;
        }
        irAlLobby(p);
    }

    public void salir(ServerPlayerEntity p) {
        inscritos.remove(p.getUuid());
        if (participa(p)) {
            eliminar(p, null);
            p.sendMessage(Text.literal("§6[Arena] §fSaliste de la pelea. Usa /arena salir otra vez para volver a tu mundo."), false);
            return;
        }
        peleadores.remove(p.getUuid());
        Eventos.restaurarAtributos(p);
        Respaldo.restaurar(p);
        p.sendMessage(Text.literal("§6[Arena] §fVolviste a tu mundo."), false);
    }

    public String auto(boolean activo) {
        auto = activo;
        autoTicks = -1;
        return "Modo automático " + (activo ? "activado: se genera, inicia y borra solo." : "desactivado: todo con comandos.");
    }

    public List<String> ranking() {
        List<String> l = new ArrayList<>();
        l.add("§6§lRANKING §7(jugadores activos)");
        int i = 1;
        for (ServerPlayerEntity p : stats.ordenar(server.getPlayerManager().getPlayerList())) {
            Estadisticas.Reg r = stats.de(p);
            l.add("§f" + i++ + ". §a" + r.nombre + " §e" + r.victorias + " victorias §c" + r.bajas + " bajas");
            if (i > 10) break;
        }
        return l;
    }

    public String iniciar() {
        if (estado != Estado.LISTA) return "La arena no está lista (estado: " + estado + ").";
        List<ServerPlayerEntity> lista = new ArrayList<>(server.getPlayerManager().getPlayerList());
        if (!inscritos.isEmpty()) lista.removeIf(p -> !inscritos.contains(p.getUuid()));
        lista.removeIf(p -> p.isDead());
        if (lista.isEmpty()) return "No hay jugadores.";

        limpiarEntidades();
        llenarCofres();
        peleadores.clear();
        vivos.clear();
        bajas.clear();
        Collections.shuffle(lista);
        int i = 0;
        int desfase = arena.islas ? azar.nextInt(arena.spawns.size()) : 0;
        for (ServerPlayerEntity p : lista) {
            if (!Respaldo.guardar(p)) continue;
            p.stopRiding();
            p.closeHandledScreen();
            p.getInventory().clear();
            p.clearStatusEffects();
            p.changeGameMode(GameMode.ADVENTURE);
            Eventos.restaurarAtributos(p);
            congelar(p, true);
            p.setHealth(p.getMaxHealth());
            p.getHungerManager().setFoodLevel(20);
            double a = 2 * Math.PI * i / lista.size();
            int x = (int) (Math.cos(a) * arena.radio * 0.82), z = (int) (Math.sin(a) * arena.radio * 0.82), y = arena.altura(x, z) + 1;
            if (arena.islas) {
                int[] sp = arena.spawns.get(((int) (i * (double) arena.spawns.size() / lista.size()) + desfase) % arena.spawns.size());
                x = sp[0];
                y = sp[1];
                z = sp[2];
            }
            i++;
            float yaw = (float) Math.toDegrees(Math.atan2(x, -z));
            p.teleport(mundo(), x + 0.5, y, z + 0.5, yaw, 0);
            vivos.add(p.getUuid());
            peleadores.add(p.getUuid());
        }
        iniciales = vivos.size();
        quitarTablaLobby();
        zona = arena.radio;
        ticks = 0;
        estado = Estado.CUENTA;
        crearTabla();
        return "Empieza la partida con " + iniciales + " jugadores.";
    }

    public String forzarFin() {
        if (estado != Estado.PELEA && estado != Estado.CUENTA) return "No hay pelea en curso.";
        terminar(mejor());
        return "Pelea terminada.";
    }

    public String borrar() {
        if (estado == Estado.VACIA || estado == Estado.BORRANDO) return "No hay nada que borrar.";
        if (estado == Estado.CUENTA || estado == Estado.PELEA || estado == Estado.FINAL) devolverATodos();
        empezarBorrado();
        return "Borrando la arena...";
    }

    public String evento(String id) {
        if (estado != Estado.PELEA) return "Solo durante una pelea.";
        Eventos.Evento e = id.isEmpty() ? Eventos.azar(azar) : Eventos.porId(id);
        if (e == null) return "Ese evento no existe.";
        lanzar(e);
        return "Evento lanzado: " + e.nombre();
    }

    // ---------------- Bucle principal ----------------

    public void tick() {
        ticks++;
        switch (estado) {
            case GENERANDO -> construir();
            case CUENTA -> cuentaAtras();
            case PELEA -> pelea();
            case FINAL -> finalizando();
            case BORRANDO -> limpiar();
            default -> {}
        }
        autoInicio();
        if (mundo() != null) {
            vigilarLobby();
            if (estado == Estado.PELEA && ticks % SEG == 0)
                for (ServerPlayerEntity p : conectados()) if (vivos.contains(p.getUuid())) Armas.efectosSet(p);
            if (ticks % SEG == 0) {
                for (ServerPlayerEntity p : mundo().getPlayers())
                    if (p.getY() < 20 && !vivos.contains(p.getUuid()))
                        p.teleport(mundo(), 0.5, LOBBY_Y + 1, 7.5, 180, 0);
                for (Entity e : mundo().getOtherEntities(null, new Box(-35, LOBBY_Y - 10, -35, 140, LOBBY_Y + 40, 35),
                        x -> x instanceof Monster))
                    e.discard();
                actualizarLobby();
            }
        }
    }

    private void construir() {
        for (int i = 0; i < 6000 && construccion.hasNext(); i++) {
            var e = construccion.next();
            mundo().setBlockState(e.getKey(), e.getValue(), FLAGS);
        }
        if (ticks % 10 == 0)
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList())
                p.sendMessage(Text.literal("§6⚒ Construyendo " + arena.nombre + "..."), true);
        if (!construccion.hasNext()) {
            estado = Estado.LISTA;
            titulo(server.getPlayerManager().getPlayerList(), "§6§l⚔ ARENA LISTA ⚔", "§e" + arena.nombre + " §7· /arena unirse");
            sonar(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f);
        }
    }

    private void cuentaAtras() {
        // Congelados en su sitio mientras cuenta
        for (ServerPlayerEntity p : conectados()) {
            congelar(p, true);
            p.setSprinting(false);
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 10, 10, false, false));
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 10, 4, false, false));
        }
        if (ticks % SEG == 0 && ticks < 10 * SEG) {
            int s = 10 - ticks / SEG;
            titulo(conectados(), (s <= 3 ? "§c§l" : "§e§l") + s, "§7" + arena.nombre);
            sonar(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), s <= 3 ? 2f : 1f);
        }
        if (ticks < 10 * SEG) return;

        estado = Estado.PELEA;
        ticks = 0;
        proximoEvento = 20 * SEG;
        for (ServerPlayerEntity p : conectados()) {
            congelar(p, false);
            p.changeGameMode(GameMode.SURVIVAL);
            equipar(p);
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 12 * SEG, 4));
        }
        titulo(conectados(), "§c§l¡A PELEAR!", "§712 segundos de inmunidad");
        sonar(SoundEvents.ENTITY_ENDER_DRAGON_GROWL, 1f);
    }

    private void equipar(ServerPlayerEntity p) {
        p.equipStack(net.minecraft.entity.EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        p.equipStack(net.minecraft.entity.EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        p.equipStack(net.minecraft.entity.EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        p.equipStack(net.minecraft.entity.EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        p.getInventory().insertStack(Armas.arma(mundo()));
        p.getInventory().insertStack(new ItemStack(Items.COOKED_BEEF, 8));
        p.getInventory().insertStack(new ItemStack(Items.OAK_PLANKS, 32));
        p.getInventory().insertStack(new ItemStack(Items.ARROW, 16));
        p.getInventory().insertStack(Armas.movimiento());
        if (arena.islas) {
            p.getInventory().insertStack(new ItemStack(Items.WHITE_WOOL, 64));
            p.getInventory().insertStack(new ItemStack(Items.WHITE_WOOL, 64));
            p.getInventory().insertStack(new ItemStack(Items.ENDER_PEARL, 2));
        }
    }

    /** Durante la cuenta atrás nadie camina ni salta. */
    private void congelar(ServerPlayerEntity p, boolean si) {
        var velocidad = p.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
        var salto = p.getAttributeInstance(EntityAttributes.GENERIC_JUMP_STRENGTH);
        if (si) {
            if (velocidad != null) velocidad.setBaseValue(0);
            if (salto != null) salto.setBaseValue(0);
        } else {
            Eventos.restaurarAtributos(p);
        }
    }

    private void pelea() {
        int seg = ticks / SEG;
        // La tormenta: quieta 30 s, se cierra hasta el minuto 4, y del 4 al 5 es muerte súbita
        if (seg < 30) zona = arena.radio;
        else if (ticks < 240 * SEG) zona = arena.radio - (arena.radio - 14) * (ticks - 30.0 * SEG) / (210.0 * SEG);
        else zona = Math.max(4, 14 - 10 * (ticks - 240.0 * SEG) / (45.0 * SEG));

        if (seg == 30 && ticks % SEG == 0) titulo(conectados(), "§4⚠ TORMENTA", "§cLa zona se cierra");
        if (ticks == 240 * SEG) {
            titulo(conectados(), "§4§l☠ MUERTE SÚBITA", "§cTodos brillan. Corre al centro");
            sonar(SoundEvents.ENTITY_WITHER_SPAWN, 1f);
        }

        for (ServerPlayerEntity p : conectados()) {
            if (!vivos.contains(p.getUuid())) continue;
            if (p.getServerWorld() != mundo() || p.getY() < 40) {
                eliminar(p, null);
                if (estado != Estado.PELEA) return;
                continue;
            }
            if (ticks >= 240 * SEG) p.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 40, 0));
            double dist = Math.hypot(p.getX(), p.getZ());
            if (ticks % SEG == 0 && dist > zona) {
                p.damage(mundo().getDamageSources().magic(), ticks >= 240 * SEG ? 6f : 2f);
                if (estado != Estado.PELEA) return;
            }
            if (ticks % 5 == 0) {
                dibujarZona(p);
                String aviso = dist > zona ? "§c§l¡ESTÁS EN LA TORMENTA! ve al centro"
                        : "§e⚔ " + bajas.getOrDefault(p.getUuid(), 0) + " bajas  §8|  §bzona a "
                        + (int) (zona - dist) + " m";
                p.sendMessage(Text.literal(aviso), true);
            }
        }

        if (ticks >= proximoEvento) {
            lanzar(Eventos.azar(azar));
            if (azar.nextInt(5) == 0) lanzar(Eventos.azar(azar)); // doble evento
            proximoEvento = ticks + (12 + azar.nextInt(10)) * SEG;
        }
        for (Iterator<Activo> it = activos.iterator(); it.hasNext(); ) {
            Activo a = it.next();
            if (ticks >= a.fin()) {
                a.evento().terminar().accept(this);
                it.remove();
            }
        }
        if (ticks % SEG == 0) actualizarInterfaz();
        if (ticks >= 300 * SEG) terminar(mejor());
    }

    private void lanzar(Eventos.Evento e) {
        // No repetir un evento que sigue activo
        if (activos.stream().anyMatch(a -> a.evento().id().equals(e.id()))) return;
        titulo(conectados(), e.color() + "§l" + e.nombre(), "§f" + e.descripcion());
        sonar(SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 1.4f);
        barraEvento.setName(Text.literal(e.color() + "★ " + e.nombre()));
        e.iniciar().accept(this);
        if (e.segundos() > 0) activos.add(new Activo(e, ticks + e.segundos() * SEG));
    }

    public List<ServerPlayerEntity> jugadoresVivos() {
        List<ServerPlayerEntity> l = conectados();
        l.removeIf(p -> !vivos.contains(p.getUuid()));
        return l;
    }

    private List<ServerPlayerEntity> conectados() {
        List<ServerPlayerEntity> l = new ArrayList<>();
        for (UUID u : peleadores) {
            ServerPlayerEntity p = server.getPlayerManager().getPlayer(u);
            if (p != null) l.add(p);
        }
        return l;
    }

    public boolean participa(ServerPlayerEntity p) {
        return (estado == Estado.CUENTA || estado == Estado.PELEA) && vivos.contains(p.getUuid());
    }

    public void eliminar(ServerPlayerEntity p, ServerPlayerEntity asesino) {
        if (!vivos.remove(p.getUuid())) return;
        if (asesino == null && p.getAttacker() instanceof ServerPlayerEntity a) asesino = a;
        if (asesino != null && asesino != p && vivos.contains(asesino.getUuid())) {
            bajas.merge(asesino.getUuid(), 1, Integer::sum);
            asesino.heal(6);
            asesino.getInventory().insertStack(Armas.arma(mundo()));
            titulo(List.of(asesino), "", "§a+1 baja · §f" + p.getName().getString());
            anunciar("§c☠ " + p.getName().getString() + " §7fue eliminado por §e" + asesino.getName().getString()
                    + " §8(quedan " + vivos.size() + ")");
        } else {
            anunciar("§c☠ " + p.getName().getString() + " §7quedó fuera §8(quedan " + vivos.size() + ")");
        }
        if (p.getServerWorld() == mundo() && p.getY() > 40) p.getInventory().dropAll();
        p.getInventory().clear();
        p.setHealth(p.getMaxHealth());
        p.clearStatusEffects();
        p.extinguish();
        p.fallDistance = 0;
        Eventos.restaurarAtributos(p);
        p.changeGameMode(GameMode.SPECTATOR);
        p.teleport(mundo(), 0.5, 95, 0.5, 0, 60);
        titulo(List.of(p), "§c§lELIMINADO", "§7Puesto #" + (vivos.size() + 1));
        actualizarInterfaz();

        if ((iniciales > 1 && vivos.size() <= 1) || vivos.isEmpty()) terminar(mejor());
    }

    private ServerPlayerEntity mejor() {
        return jugadoresVivos().stream().max(Comparator
                .<ServerPlayerEntity>comparingDouble(p -> p.getHealth() / p.getMaxHealth())
                .thenComparingInt(p -> bajas.getOrDefault(p.getUuid(), 0))).orElse(null);
    }

    private void terminar(ServerPlayerEntity ganador) {
        estado = Estado.FINAL;
        ticks = 0;
        quitarEventos();
        for (ServerPlayerEntity p : conectados()) stats.de(p).bajas += bajas.getOrDefault(p.getUuid(), 0);
        if (ganador != null) stats.de(ganador).victorias++;
        stats.guardar();
        String nombre = ganador == null ? "Nadie" : ganador.getName().getString();
        titulo(server.getPlayerManager().getPlayerList(), "§6§l🏆 " + nombre,
                ganador == null ? "§7Empate" : "§egana con " + bajas.getOrDefault(ganador.getUuid(), 0) + " bajas");
        sonar(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f);
        if (ganador != null) {
            ganador.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 40 * SEG, 4));
            ganador.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 40 * SEG, 0));
        }
    }

    private void finalizando() {
        int quedan = 30 - ticks / SEG;
        if (ticks % SEG == 0) {
            barra.setName(Text.literal("§eLa arena se borra en §c" + Math.max(0, quedan) + " s"));
            barra.setPercent(Math.max(0, quedan) / 30f);
            barraEvento.setVisible(false);
            if (quedan <= 5 && quedan > 0) sonar(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), 1f);
        }
        if (ticks >= 30 * SEG) {
            todosAlLobby();
            empezarBorrado();
        }
    }

    // ---------------- Limpieza ----------------

    private void devolverATodos() {
        quitarEventos();
        for (ServerPlayerEntity p : conectados()) {
            Eventos.restaurarAtributos(p);
            Respaldo.restaurar(p);
        }
        peleadores.clear();
        vivos.clear();
        inscritos.clear();
        quitarInterfaz();
    }

    /** Con el modo automático, la partida arranca sola cuando hay 2 o más jugadores en el lobby. */
    private void autoInicio() {
        if (!auto || estado != Estado.LISTA || mundo() == null) {
            autoTicks = -1;
            return;
        }
        List<ServerPlayerEntity> lobby = new ArrayList<>();
        for (ServerPlayerEntity p : mundo().getPlayers()) if (p.getY() >= LOBBY_Y - 50 && !p.isDead()) lobby.add(p);
        if (lobby.size() < 2) {
            autoTicks = -1;
            return;
        }
        if (autoTicks < 0) {
            autoTicks = 30 * SEG;
            anunciar("§e¡Ya hay jugadores! La partida empieza en 30 segundos.");
        }
        autoTicks--;
        int seg = autoTicks / SEG;
        if (autoTicks % SEG == 0 && seg > 0 && (seg == 20 || seg == 10 || seg <= 5))
            for (ServerPlayerEntity p : lobby) p.sendMessage(Text.literal("§eComienza en §c" + seg), true);
        if (autoTicks <= 0) {
            autoTicks = -1;
            inscritos.clear();
            for (ServerPlayerEntity p : lobby) inscritos.add(p.getUuid());
            iniciar();
        }
    }

    private void todosAlLobby() {
        quitarEventos();
        quitarInterfaz();
        for (ServerPlayerEntity p : conectados()) irAlLobby(p);
        peleadores.clear();
        vivos.clear();
        inscritos.clear();
    }

    private void quitarEventos() {
        for (Activo a : activos) a.evento().terminar().accept(this);
        activos.clear();
    }

    private void empezarBorrado() {
        // Sacar a cualquiera que siga dentro (espectadores, curiosos)
        for (ServerPlayerEntity p : new ArrayList<>(mundo().getPlayers()))
            if (p.getY() < LOBBY_Y - 50) irAlLobby(p);
        limpiarEntidades();
        bx = -arena.radio - 3;
        bz = -arena.radio - 3;
        by = 140;
        estado = Estado.BORRANDO;
    }

    private void limpiar() {
        int lado = arena.radio + 3;
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (int revisados = 0, cambiados = 0; revisados < 40000 && cambiados < 8000; revisados++) {
            pos.set(bx, by, bz);
            if (!mundo().getBlockState(pos).isAir()) {
                BlockEntity be = mundo().getBlockEntity(pos);
                if (be instanceof Inventory inv) inv.clear();
                mundo().setBlockState(pos, Blocks.AIR.getDefaultState(), FLAGS);
                cambiados++;
            }
            if (++bx > lado) {
                bx = -lado;
                if (++bz > lado) {
                    bz = -lado;
                    if (--by < 40) {
                        borradoTerminado();
                        return;
                    }
                }
            }
        }
    }

    private void borradoTerminado() {
        limpiarEntidades();
        estado = Estado.VACIA;
        arena = null;
        try {
            Files.deleteIfExists(Respaldo.carpeta(server).resolve("arena.dat"));
        } catch (IOException e) {
            e.printStackTrace();
        }
        anunciar("§aArena borrada. §fSiguiente mapa: §e" + nombreProx());
        if (auto && mundo() != null) generar(ultimoRadio);
    }

    private void limpiarEntidades() {
        int r = arena.radio + 10;
        for (Entity e : mundo().getOtherEntities(null, new Box(-r, 0, -r, r, 250, r), x -> !(x instanceof ServerPlayerEntity)))
            e.discard();
    }

    private void llenarCofres() {
        for (BlockPos pos : arena.cofres) llenar(pos, 0);
        for (BlockPos pos : arena.cofresBoveda) llenar(pos, 2);
        for (BlockPos pos : arena.cofresCentro) llenar(pos, 1);
    }

    public void llenar(BlockPos pos, boolean legendario) {
        llenar(pos, legendario ? 2 : 0);
    }

    /** Un cofre con 'legendarios' objetos de élite y el resto de botín normal. */
    private void llenar(BlockPos pos, int legendarios) {
        if (mundo().getBlockEntity(pos) instanceof ChestBlockEntity cofre) {
            cofre.clear();
            int n = 4 + azar.nextInt(4);
            for (int i = 0; i < n; i++)
                cofre.setStack(azar.nextInt(27), i < legendarios ? Armas.legendario(mundo()) : Armas.botin(mundo()));
        }
    }

    // ---------------- Conexiones ----------------

    public void alEntrar(ServerPlayerEntity p) {
        if (!vivos.contains(p.getUuid())) {
            Eventos.restaurarAtributos(p);
            Respaldo.restaurar(p);
            irAlLobby(p); // el lobby es el punto de entrada del mundo
        }
    }

    public void alSalir(ServerPlayerEntity p) {
        inscritos.remove(p.getUuid());
        barra.removePlayer(p);
        barraEvento.removePlayer(p);
        if (participa(p)) eliminar(p, null);
        peleadores.remove(p.getUuid());
    }

    /** Evita muertes reales del ganador durante los 30 segundos finales. */
    public boolean salvarEnFinal(ServerPlayerEntity p) {
        if (estado != Estado.FINAL || !peleadores.contains(p.getUuid())) return false;
        p.setHealth(p.getMaxHealth());
        p.fallDistance = 0;
        p.teleport(mundo(), 0.5, 95, 0.5, 0, 60);
        p.changeGameMode(GameMode.SPECTATOR);
        return true;
    }

    public void apagar() {
        quitarTablaLobby();
        if (estado == Estado.CUENTA || estado == Estado.PELEA || estado == Estado.FINAL) devolverATodos();
        quitarInterfaz();
    }


    // ---------------- Lobby ----------------

    public boolean estaEnLobby(ServerPlayerEntity p) {
        return mundo() != null && p.getServerWorld() == mundo() && p.getY() >= LOBBY_Y - 50;
    }

    public void irAlLobby(ServerPlayerEntity p) {
        if (mundo() == null) return;
        construirLobby();
        if (!Respaldo.guardar(p)) return;
        p.stopRiding();
        p.closeHandledScreen();
        p.getInventory().clear();
        p.clearStatusEffects();
        p.extinguish();
        p.fallDistance = 0;
        Eventos.restaurarAtributos(p);
        p.changeGameMode(GameMode.ADVENTURE);
        p.setHealth(p.getMaxHealth());
        p.getHungerManager().setFoodLevel(20);
        double a = azar.nextDouble() * Math.PI * 2, r = 5 + azar.nextInt(5);
        double x = Math.cos(a) * r, z = Math.sin(a) * r;
        progreso.remove(p.getUuid());
        p.teleport(mundo(), x + 0.5, LOBBY_Y + 1, z + 0.5, (float) Math.toDegrees(Math.atan2(x, -z)), 0);
        p.sendMessage(Text.literal("§6[Arena] §fEstás en el lobby. §7/arena salir §fpara volver a tu mundo."), false);
    }

    private static final int R_LOBBY = 24;
    private final List<int[]> parkour = new ArrayList<>(); // x, y, z, tipo (0 normal, 1 checkpoint, 2 meta)
    private final Map<UUID, Integer> progreso = new HashMap<>();

    private void calcularParkour() {
        parkour.clear();
        int x = 31, y = LOBBY_Y, z = 0;
        parkour.add(new int[]{x, y, z, 1});
        for (int i = 1; i <= 24; i++) {
            int dy = i % 3 == 1 ? 1 : 0;
            int dx = (dy == 0 && i % 7 == 3) ? 4 : 3;
            int dz = switch (i % 5) {
                case 0 -> 1;
                case 2 -> -1;
                default -> 0;
            };
            x += dx;
            y += dy;
            z += dz;
            parkour.add(new int[]{x, y, z, i % 8 == 0 ? 1 : 0});
        }
        parkour.add(new int[]{x + 4, y + 1, z, 2});
    }

    private void construirLobby() {
        ServerWorld w = mundo();
        if (w == null) return;
        final int R = R_LOBBY, Y = LOBBY_Y;
        BlockPos marca = new BlockPos(0, Y - 3, 0);
        if (w.getBlockState(marca).isOf(Blocks.CRYING_OBSIDIAN)) return;
        BlockState aire = Blocks.AIR.getDefaultState();
        for (int x = -R - 3; x <= R + 3; x++)
            for (int z = -R - 3; z <= R + 3; z++)
                for (int y = Y - 16; y <= Y + 20; y++) {
                    BlockPos q = new BlockPos(x, y, z);
                    if (!w.getBlockState(q).isAir()) w.setBlockState(q, aire, FLAGS);
                }
        Random flor = new Random(4242);
        BlockState hojasRosa = Blocks.CHERRY_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, true);
        BlockState hojasRoble = Blocks.OAK_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, true);
        Block[] flores = {Blocks.DANDELION, Blocks.POPPY, Blocks.CORNFLOWER, Blocks.PINK_TULIP, Blocks.ALLIUM, Blocks.OXEYE_DAISY};
        for (int x = -R; x <= R; x++)
            for (int z = -R; z <= R; z++) {
                double d = Math.hypot(x, z);
                if (d > R) continue;
                boolean puertaEste = x > 0 && Math.abs(z) <= 3;
                Block piso, base = Blocks.DEEPSLATE_TILES;
                if (d <= 2.6) piso = Blocks.WATER;
                else if (d <= 3.6) piso = Blocks.QUARTZ_BLOCK;
                else if (d <= 7) piso = ((x + z) & 1) == 0 ? Blocks.SMOOTH_QUARTZ : Blocks.POLISHED_DIORITE;
                else if (d <= 8) piso = Blocks.GOLD_BLOCK;
                else if (d <= 10) piso = Blocks.POLISHED_BLACKSTONE;
                else if (d > R - 2) piso = (x + z) % 5 == 0 ? Blocks.SEA_LANTERN : Blocks.QUARTZ_BLOCK;
                else if (Math.abs(x) <= 2 || Math.abs(z) <= 2) piso = Blocks.STONE_BRICKS;
                else {
                    piso = Blocks.GRASS_BLOCK;
                    base = Blocks.DIRT;
                }
                w.setBlockState(new BlockPos(x, Y, z), piso.getDefaultState(), FLAGS);
                w.setBlockState(new BlockPos(x, Y - 1, z), base.getDefaultState(), FLAGS);
                int fondo = (int) ((R - d) * 0.45) + 2;
                for (int k = 2; k <= fondo; k++)
                    w.setBlockState(new BlockPos(x, Y - k, z),
                            ((x + z + k) % 3 == 0 ? Blocks.DEEPSLATE : Blocks.TUFF).getDefaultState(), FLAGS);
                if (piso == Blocks.GRASS_BLOCK && flor.nextInt(100) < 28)
                    w.setBlockState(new BlockPos(x, Y + 1, z),
                            (flor.nextInt(3) == 0 ? Blocks.SHORT_GRASS : flores[flor.nextInt(flores.length)]).getDefaultState(), FLAGS);
                if (d > R - 2 && !puertaEste)
                    w.setBlockState(new BlockPos(x, Y + 1, z), Blocks.QUARTZ_SLAB.getDefaultState(), FLAGS);
                if (d > R - 1 && !puertaEste)
                    for (int y = 2; y <= 14; y++)
                        w.setBlockState(new BlockPos(x, Y + y, z), Blocks.BARRIER.getDefaultState(), FLAGS);
            }
        // Fuente central
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++) {
                double d = Math.hypot(x, z);
                if (d > 2.6 && d <= 3.6) w.setBlockState(new BlockPos(x, Y + 1, z), Blocks.QUARTZ_BLOCK.getDefaultState(), FLAGS);
            }
        for (int x = -1; x <= 1; x++)
            for (int z = -1; z <= 1; z++)
                w.setBlockState(new BlockPos(x, Y - 1, z), Blocks.IRON_BLOCK.getDefaultState(), FLAGS);
        w.setBlockState(new BlockPos(0, Y, 0), Blocks.BEACON.getDefaultState(), FLAGS);
        // Tótems de la plaza
        for (int sx : new int[]{-6, 6})
            for (int sz : new int[]{-6, 6}) {
                for (int y = 1; y <= 4; y++)
                    w.setBlockState(new BlockPos(sx, Y + y, sz), Blocks.QUARTZ_PILLAR.getDefaultState(), FLAGS);
                w.setBlockState(new BlockPos(sx, Y + 5, sz), Blocks.SEA_LANTERN.getDefaultState(), FLAGS);
            }
        // Farolas
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6 + Math.PI / 12;
            int fx = (int) Math.round(Math.cos(a) * 11.5), fz = (int) Math.round(Math.sin(a) * 11.5);
            if (Math.abs(fx) <= 3 || Math.abs(fz) <= 3) continue;
            for (int y = 1; y <= 3; y++) w.setBlockState(new BlockPos(fx, Y + y, fz), Blocks.OAK_FENCE.getDefaultState(), FLAGS);
            w.setBlockState(new BlockPos(fx, Y + 4, fz), Blocks.LANTERN.getDefaultState(), FLAGS);
        }
        // Árboles
        for (int intento = 0, n = 0; intento < 200 && n < 16; intento++) {
            double a = flor.nextDouble() * Math.PI * 2, d = 13 + flor.nextDouble() * 8;
            int tx = (int) (Math.cos(a) * d), tz = (int) (Math.sin(a) * d);
            if (Math.abs(tx) <= 4 || Math.abs(tz) <= 4) continue;
            boolean rosa = n % 2 == 0;
            int alto = 4 + flor.nextInt(2);
            BlockState hojas = rosa ? hojasRosa : hojasRoble;
            for (int dx = -2; dx <= 2; dx++)
                for (int dy = -1; dy <= 2; dy++)
                    for (int dz = -2; dz <= 2; dz++)
                        if (dx * dx + dy * dy * 2 + dz * dz <= 5)
                            w.setBlockState(new BlockPos(tx + dx, Y + 1 + alto + dy, tz + dz), hojas, FLAGS);
            for (int y = 1; y <= alto; y++)
                w.setBlockState(new BlockPos(tx, Y + y, tz), (rosa ? Blocks.CHERRY_LOG : Blocks.OAK_LOG).getDefaultState(), FLAGS);
            n++;
        }
        // Arcos de entrada en los cuatro puntos cardinales
        int[][] dirs = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
        for (int[] u : dirs) {
            int cx = u[0] * 21, cz = u[1] * 21, px = -u[1], pz = u[0];
            for (int t : new int[]{-4, 4})
                for (int y = 1; y <= 6; y++)
                    w.setBlockState(new BlockPos(cx + px * t, Y + y, cz + pz * t), Blocks.QUARTZ_PILLAR.getDefaultState(), FLAGS);
            for (int t = -4; t <= 4; t++)
                w.setBlockState(new BlockPos(cx + px * t, Y + 7, cz + pz * t),
                        Math.abs(t) == 4 || t == 0 ? Blocks.CHISELED_QUARTZ_BLOCK.getDefaultState() : Blocks.QUARTZ_SLAB.getDefaultState(), FLAGS);
            w.setBlockState(new BlockPos(cx, Y + 6, cz), Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true), FLAGS);
        }
        // Puente al parkour
        for (int x = R - 2; x <= 31; x++)
            for (int z = -2; z <= 2; z++) {
                w.setBlockState(new BlockPos(x, Y, z), (x % 4 == 0 ? Blocks.SEA_LANTERN : Blocks.QUARTZ_BLOCK).getDefaultState(), FLAGS);
                if (Math.abs(z) == 2 && x > R) w.setBlockState(new BlockPos(x, Y + 1, z), Blocks.OAK_FENCE.getDefaultState(), FLAGS);
            }
        // Parkour
        Block[] colores = {Blocks.WHITE_CONCRETE, Blocks.LIGHT_BLUE_CONCRETE, Blocks.CYAN_CONCRETE, Blocks.LIME_CONCRETE,
                Blocks.YELLOW_CONCRETE, Blocks.ORANGE_CONCRETE, Blocks.PINK_CONCRETE, Blocks.MAGENTA_CONCRETE};
        for (int i = 0; i < parkour.size(); i++) {
            int[] a = parkour.get(i);
            int radio = a[3] == 2 ? 2 : a[3] == 1 ? 1 : 0;
            Block b = a[3] == 2 ? Blocks.GOLD_BLOCK : a[3] == 1 ? Blocks.EMERALD_BLOCK : colores[i % colores.length];
            for (int dx = -radio; dx <= radio; dx++)
                for (int dz = -radio; dz <= radio; dz++)
                    w.setBlockState(new BlockPos(a[0] + dx, a[1], a[2] + dz), b.getDefaultState(), FLAGS);
        }
        int[] meta = parkour.get(parkour.size() - 1);
        for (int dx : new int[]{-2, 2})
            for (int dz : new int[]{-2, 2}) {
                for (int y = 1; y <= 3; y++)
                    w.setBlockState(new BlockPos(meta[0] + dx, meta[1] + y, meta[2] + dz), Blocks.QUARTZ_PILLAR.getDefaultState(), FLAGS);
                w.setBlockState(new BlockPos(meta[0] + dx, meta[1] + 4, meta[2] + dz), Blocks.SEA_LANTERN.getDefaultState(), FLAGS);
            }
        w.setBlockState(marca, Blocks.CRYING_OBSIDIAN.getDefaultState(), FLAGS);
    }

    /** Rescata a quien cae del parkour y revisa checkpoints y meta. Se llama cada tick. */
    private void vigilarLobby() {
        for (ServerPlayerEntity p : mundo().getPlayers()) {
            if (vivos.contains(p.getUuid())) continue;
            double y = p.getY();
            if (y < LOBBY_Y - 60 || y > LOBBY_Y + 60) continue;
            boolean enParkour = p.getX() > R_LOBBY - 2;
            if (y < LOBBY_Y - 6) {
                if (p.interactionManager.getGameMode() != GameMode.ADVENTURE) continue;
                if (enParkour) {
                    int[] c = parkour.get(Math.min(progreso.getOrDefault(p.getUuid(), 0), parkour.size() - 1));
                    p.teleport(mundo(), c[0] + 0.5, c[1] + 1, c[2] + 0.5, -90, 0);
                } else {
                    p.teleport(mundo(), 0.5, LOBBY_Y + 1, 7.5, 180, 0);
                }
                p.fallDistance = 0;
                p.setVelocity(0, 0, 0);
                p.velocityModified = true;
                continue;
            }
            if (!enParkour || ticks % 5 != 0) continue;
            int actual = progreso.getOrDefault(p.getUuid(), 0);
            for (int j = parkour.size() - 1; j > actual; j--) {
                int[] a = parkour.get(j);
                if (a[3] == 0) continue;
                double r = a[3] == 2 ? 3 : 2.2;
                if (Math.abs(p.getX() - (a[0] + 0.5)) > r || Math.abs(p.getZ() - (a[2] + 0.5)) > r) continue;
                if (y < a[1] || y > a[1] + 2.5) continue;
                if (a[3] == 2) {
                    titulo(List.of(p), "§a§l¡PARKOUR COMPLETADO!", "§7Mucha agilidad");
                    mundo().spawnParticles(ParticleTypes.FIREWORK, p.getX(), p.getY() + 1, p.getZ(), 60, 1, 1, 1, 0.15);
                    progreso.remove(p.getUuid());
                    p.teleport(mundo(), 0.5, LOBBY_Y + 1, 7.5, 180, 0);
                } else {
                    progreso.put(p.getUuid(), j);
                    p.sendMessage(Text.literal("§aCheckpoint guardado"), true);
                }
                break;
            }
        }
    }

    private void lineaLobby(int orden, String texto) {
        ScoreAccess s = server.getScoreboard().getOrCreateScore(ScoreHolder.fromName("arena_lb" + orden), tablaLobby);
        s.setScore(orden);
        s.setDisplayText(Text.literal(texto));
        s.setNumberFormat(BlankNumberFormat.INSTANCE);
    }

    private void quitarTablaLobby() {
        if (tablaLobby == null) return;
        server.getScoreboard().removeObjective(tablaLobby);
        if (tablaAnteriorLobby != null)
            server.getScoreboard().setObjectiveSlot(ScoreboardDisplaySlot.SIDEBAR, tablaAnteriorLobby);
        tablaLobby = null;
    }

    private void actualizarLobby() {
        boolean fueraDePelea = estado == Estado.VACIA || estado == Estado.GENERANDO
                || estado == Estado.LISTA || estado == Estado.BORRANDO;
        int enLobby = 0;
        if (fueraDePelea)
            for (ServerPlayerEntity p : mundo().getPlayers()) if (p.getY() >= LOBBY_Y - 50) enLobby++;
        if (enLobby == 0) {
            quitarTablaLobby();
            return;
        }
        var marcador = server.getScoreboard();
        if (tablaLobby == null) {
            var vieja = marcador.getNullableObjective("arenapvp_lobby");
            if (vieja != null) marcador.removeObjective(vieja);
            tablaAnteriorLobby = marcador.getObjectiveForSlot(ScoreboardDisplaySlot.SIDEBAR);
            tablaLobby = marcador.addObjective("arenapvp_lobby", ScoreboardCriterion.DUMMY,
                    Text.literal("§b§l✦ ARENA CAOS ✦"), ScoreboardCriterion.RenderType.INTEGER, false, null);
            marcador.setObjectiveSlot(ScoreboardDisplaySlot.SIDEBAR, tablaLobby);
        }
        boolean hayArena = arena != null && (estado == Estado.LISTA || estado == Estado.GENERANDO);
        String siguiente = hayArena ? arena.nombre : nombreProx();
        String situacion = switch (estado) {
            case GENERANDO -> "§6Construyendo...";
            case LISTA -> auto ? (autoTicks > 0 ? "§eInicia en " + (autoTicks / SEG + 1) + " s" : "§aLista · faltan jugadores (2)") : "§aLista · /arena iniciar";
            case BORRANDO -> "§7Limpiando arena...";
            default -> "§7Esperando · /arena generar";
        };
        lineaLobby(13, "§e§lSIGUIENTE MAPA");
        lineaLobby(12, "§f" + siguiente);
        lineaLobby(11, " ");
        lineaLobby(10, situacion);
        lineaLobby(9, "  ");
        lineaLobby(8, "§6§lRANKING");
        List<ServerPlayerEntity> top = stats.ordenar(server.getPlayerManager().getPlayerList());
        for (int i = 0; i < 5; i++) {
            if (i < top.size()) {
                Estadisticas.Reg r = stats.de(top.get(i));
                lineaLobby(7 - i, "§f" + (i + 1) + ". §a" + r.nombre + " §e" + r.victorias + "★ §c" + r.bajas + "☠");
            } else {
                lineaLobby(7 - i, " ".repeat(i + 3));
            }
        }
        lineaLobby(2, "   ");
        lineaLobby(1, "§7En el lobby: §f" + enLobby);
    }

    // ---------------- Interfaz ----------------

    private void crearTabla() {
        var marcador = server.getScoreboard();
        var vieja = marcador.getNullableObjective("arenapvp");
        if (vieja != null) marcador.removeObjective(vieja);
        tablaAnterior = marcador.getObjectiveForSlot(ScoreboardDisplaySlot.SIDEBAR);
        tabla = marcador.addObjective("arenapvp", ScoreboardCriterion.DUMMY, Text.literal("§6§l⚔ ARENA CAOS ⚔"),
                ScoreboardCriterion.RenderType.INTEGER, false, null);
        marcador.setObjectiveSlot(ScoreboardDisplaySlot.SIDEBAR, tabla);
    }

    private void linea(int orden, String texto) {
        ScoreAccess s = server.getScoreboard().getOrCreateScore(ScoreHolder.fromName("arena_l" + orden), tabla);
        s.setScore(orden);
        s.setDisplayText(Text.literal(texto));
        s.setNumberFormat(BlankNumberFormat.INSTANCE);
    }

    private void actualizarInterfaz() {
        if (tabla == null || estado != Estado.PELEA) return;
        int seg = ticks / SEG;
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            barra.addPlayer(p);
            barraEvento.addPlayer(p);
        }
        int quedan = Math.max(0, 300 - seg);
        barra.setName(Text.literal(String.format("§c⏱ %d:%02d  §8|  §a♥ Vivos: %d/%d", quedan / 60, quedan % 60, vivos.size(), iniciales)));
        barra.setPercent(quedan / 300f);
        int falta = Math.max(0, (proximoEvento - ticks) / SEG);
        barraEvento.setVisible(true);
        barraEvento.setPercent(Math.min(1f, falta / 20f));

        linea(10, "§e" + arena.nombre);
        linea(9, " ");
        linea(8, "§fZona: §b" + (int) zona + " m");
        linea(7, "§fPróximo evento: §d" + falta + " s");
        linea(6, "  ");
        linea(5, "§6§lTOP BAJAS");
        List<ServerPlayerEntity> top = conectados();
        top.sort(Comparator.comparingInt((ServerPlayerEntity p) -> bajas.getOrDefault(p.getUuid(), 0)).reversed());
        for (int i = 0; i < 4; i++) {
            if (i < top.size()) {
                ServerPlayerEntity p = top.get(i);
                linea(4 - i, (vivos.contains(p.getUuid()) ? "§a" : "§8§m") + p.getName().getString()
                        + " §f" + bajas.getOrDefault(p.getUuid(), 0));
            }
        }
    }

    private void quitarInterfaz() {
        barra.clearPlayers();
        barraEvento.clearPlayers();
        if (tabla != null) {
            server.getScoreboard().removeObjective(tabla);
            if (tablaAnterior != null)
                server.getScoreboard().setObjectiveSlot(ScoreboardDisplaySlot.SIDEBAR, tablaAnterior);
            tabla = null;
        }
    }

    private void dibujarZona(ServerPlayerEntity p) {
        double centro = Math.atan2(p.getZ(), p.getX());
        for (int i = -10; i <= 10; i++) {
            double a = centro + i * 1.5 / zona;
            for (int h = 0; h < 3; h++)
                mundo().spawnParticles(p, ParticleTypes.SOUL_FIRE_FLAME, true,
                        Math.cos(a) * zona, p.getY() + h * 1.5, Math.sin(a) * zona, 1, 0, 0.3, 0, 0);
        }
    }

    public void titulo(List<ServerPlayerEntity> quienes, String titulo, String sub) {
        for (ServerPlayerEntity p : quienes) {
            p.networkHandler.sendPacket(new TitleFadeS2CPacket(5, 40, 10));
            p.networkHandler.sendPacket(new SubtitleS2CPacket(Text.literal(sub)));
            p.networkHandler.sendPacket(new TitleS2CPacket(Text.literal(titulo)));
        }
    }

    private void sonar(SoundEvent sonido, float tono) {
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList())
            p.playSoundToPlayer(sonido, SoundCategory.MASTER, 0.7f, tono);
    }

    public void anunciar(String mensaje) {
        server.getPlayerManager().broadcast(Text.literal("§6[Arena] §f" + mensaje), false);
    }
}
