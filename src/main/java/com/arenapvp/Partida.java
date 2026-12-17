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
import net.minecraft.block.LadderBlock;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Direction;
import org.joml.Vector3f;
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

    public static final int LOBBY_X = -600, LOBBY_Z = 0, LOBBY_Y = 200; // lejos de la arena para que no le haga sombra
    private static final int RADIO_AUTO = 150, RADIO_ISLAS = 75, RADIO_CTF = 100;
    public Estadisticas stats;
    private long proxSemilla;
    private int temaActual = -1;
    private int proxModo; // 0 normal, 1 islas, 2 captura la bandera
    private boolean auto = true;
    private int autoTicks = -1;

    public Partida(MinecraftServer server) {
        this.server = server;
        try { // recuperar una arena que quedó construida antes de reiniciar
            var archivo = Respaldo.carpeta(server).resolve("arena.dat");
            if (Files.exists(archivo)) {
                NbtCompound n = NbtIo.readCompressed(archivo, NbtSizeTracker.ofUnlimitedBytes());
                arena = new Arena(n.getInt("radio"), n.getLong("semilla"), n.contains("modo") ? n.getInt("modo") : 0);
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
        if (auto && arena == null && mundo() != null) generarAuto();
    }

    private void elegirProxima() {
        long semilla;
        do {
            semilla = azar.nextLong();
        } while (Arena.TOTAL_TEMAS > 1 && Arena.indiceTema(semilla) == temaActual);
        proxSemilla = semilla;
        int r = azar.nextInt(10);
        proxModo = r < 5 ? 0 : r < 8 ? 1 : 2;
    }

    private String nombreProx() {
        return Arena.PREFIJOS[proxModo] + Arena.nombreTema(proxSemilla);
    }

    public ServerWorld mundo() {
        return server.getWorld(MUNDO);
    }

    // ---------------- Comandos ----------------

    public String generar(int radio) {
        return generar(radio, proxModo);
    }

    public String generarIslas(int radio) {
        return generar(radio, 1);
    }

    public String generarBandera(int radio) {
        return generar(radio, 2);
    }

    private String generarAuto() {
        return generar(proxModo == 1 ? RADIO_ISLAS : proxModo == 2 ? RADIO_CTF : RADIO_AUTO, proxModo);
    }

    public String generar(int radio, int modo) {
        if (mundo() == null) return "No existe la dimensión de la arena. Revisa que el mod cargó bien.";
        if (estado != Estado.VACIA) return "Ya hay una arena (estado: " + estado + "). Usa /arena borrar primero.";
        if (modo == 1) radio = Math.min(radio, RADIO_ISLAS);
        if (modo == 2) radio = Math.min(radio, 130);
        arena = new Arena(radio, proxSemilla, modo);
        temaActual = Arena.indiceTema(proxSemilla);
        elegirProxima();
        construccion = arena.bloques.entrySet().iterator();
        estado = Estado.GENERANDO;
        try {
            NbtCompound n = new NbtCompound();
            n.putInt("radio", radio);
            n.putLong("semilla", arena.semilla);
            n.putInt("modo", modo);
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
            abandonar(p);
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
        nEquipos = arena.ctf ? Math.max(2, Math.min(4, (lista.size() + 1) / 2)) : 0;
        equipoDe.clear();
        int[] usados = new int[4];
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
            if (arena.ctf) {
                int k = i % nEquipos;
                int[] sp = arena.spawnsEquipo.get(k).get(usados[k]++ % 4);
                x = sp[0];
                y = sp[1];
                z = sp[2];
                equipoDe.put(p.getUuid(), k);
            }
            i++;
            float yaw = (float) Math.toDegrees(Math.atan2(x, -z));
            p.teleport(mundo(), x + 0.5, y, z + 0.5, yaw, 0);
            vivos.add(p.getUuid());
            peleadores.add(p.getUuid());
        }
        iniciales = vivos.size();
        if (arena.ctf) prepararCTF();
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
                        p.teleport(mundo(), LOBBY_X + 0.5, LOBBY_Y + 1, LOBBY_Z + 7.5, 180, 0);
                for (Entity e : mundo().getOtherEntities(null, new Box(LOBBY_X - 35, LOBBY_Y - 10, LOBBY_Z - 35, LOBBY_X + 230, LOBBY_Y + 45, LOBBY_Z + 35),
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
        if (arena.ctf) {
            equiparCTF(p);
            return;
        }
        p.equipStack(net.minecraft.entity.EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        p.equipStack(net.minecraft.entity.EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        p.equipStack(net.minecraft.entity.EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        p.equipStack(net.minecraft.entity.EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        p.getInventory().insertStack(Armas.armaX());
        p.getInventory().insertStack(Armas.utilX());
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
        if (arena.ctf) {
            peleaCTF();
            return;
        }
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

        if (zona < arena.radio - 1 && ticks % 50 == 0) {
            List<ServerPlayerEntity> vs = jugadoresVivos();
            if (!vs.isEmpty()) relampagoEnZona(vs.get(azar.nextInt(vs.size())));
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
                if (dist > zona) p.addStatusEffect(new StatusEffectInstance(StatusEffects.DARKNESS, 60, 0, false, false));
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

    private void abandonar(ServerPlayerEntity p) {
        if (arena != null && arena.ctf) abandonarCTF(p);
        else eliminar(p, null);
    }

    public void eliminar(ServerPlayerEntity p, ServerPlayerEntity asesino) {
        if (arena != null && arena.ctf && estado == Estado.PELEA && vivos.contains(p.getUuid())) {
            muerteCTF(p, asesino != null ? asesino : p.getAttacker() instanceof ServerPlayerEntity a ? a : null);
            return;
        }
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
        if (arena != null && arena.ctf) {
            terminarCTF(equipoLider());
            return;
        }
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
        if (auto && mundo() != null) generarAuto();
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
        if (participa(p)) abandonar(p);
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

    private static final int R_LOBBY = 28;
    private final List<int[]> parkour = new ArrayList<>(); // x, y, z (relativos al lobby), tipo
    private final List<int[]> torres = new ArrayList<>();
    private final Map<UUID, Integer> progreso = new HashMap<>();
    private final Map<UUID, Integer> inicioParkour = new HashMap<>();
    private final Map<UUID, Integer> mejorParkour = new HashMap<>();
    private boolean holosPendientes = true;
    private String holoMapaPrev = "", holoRankPrev = "";

    private BlockPos lb(int x, int y, int z) {
        return new BlockPos(LOBBY_X + x, y, LOBBY_Z + z);
    }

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
        inicioParkour.remove(p.getUuid());
        p.teleport(mundo(), LOBBY_X + x + 0.5, LOBBY_Y + 1, LOBBY_Z + z + 0.5, (float) Math.toDegrees(Math.atan2(x, -z)), 0);
        titulo(List.of(p), "§6§l⚔ ARENA CAOS ⚔", "§7Bienvenido al lobby · §f/arena salir §7para volver");
    }

    private void calcularParkour() {
        parkour.clear();
        torres.clear();
        int x = 31, y = 0, z = 0, cont = 0;
        parkour.add(new int[]{x, y, z, 1});
        String ruta = "n n n n n n C i i i i i C s s s s C g g g g g C t C v v v v v v M";
        for (String t : ruta.split(" ")) {
            switch (t) {
                case "C" -> {
                    x += 4;
                    parkour.add(new int[]{x, y, z, 1});
                }
                case "t" -> {
                    torres.add(new int[]{x, y, z});
                    x += 4;
                    y += 7;
                    parkour.add(new int[]{x, y, z, 1});
                }
                case "M" -> {
                    x += 4;
                    y += 1;
                    parkour.add(new int[]{x, y, z, 2});
                }
                case "v" -> {
                    x += 2;
                    y += 1;
                    parkour.add(new int[]{x, y, z, 6});
                }
                default -> {
                    cont++;
                    int dz = switch (cont % 5) {
                        case 0 -> 1;
                        case 2 -> -1;
                        default -> 0;
                    };
                    int tipo = t.equals("i") ? 3 : t.equals("s") ? 4 : t.equals("g") ? 5 : 0;
                    int dy = tipo == 0 && cont % 4 == 1 ? 1 : 0;
                    x += 3;
                    z += dz;
                    y += dy;
                    parkour.add(new int[]{x, y, z, tipo});
                }
            }
        }
    }

    private void limpiarLobbyViejo(ServerWorld w) {
        if (!w.getBlockState(new BlockPos(0, LOBBY_Y - 3, 0)).isOf(Blocks.CRYING_OBSIDIAN)) return;
        BlockState aire = Blocks.AIR.getDefaultState();
        for (int x = -30; x <= 125; x++)
            for (int z = -30; z <= 30; z++)
                for (int y = LOBBY_Y - 16; y <= LOBBY_Y + 25; y++) {
                    BlockPos q = new BlockPos(x, y, z);
                    if (!w.getBlockState(q).isAir()) w.setBlockState(q, aire, FLAGS);
                }
    }

    private void poner(ServerWorld w, int x, int y, int z, Block b) {
        w.setBlockState(lb(x, y, z), b.getDefaultState(), FLAGS);
    }

    private void poner(ServerWorld w, int x, int y, int z, BlockState b) {
        w.setBlockState(lb(x, y, z), b, FLAGS);
    }

    private void arbolLobby(ServerWorld w, int tx, int tz, int tipo) {
        Block tronco = tipo == 0 ? Blocks.CHERRY_LOG : tipo == 1 ? Blocks.OAK_LOG : Blocks.BIRCH_LOG;
        BlockState hojas = (tipo == 0 ? Blocks.CHERRY_LEAVES : tipo == 1 ? Blocks.OAK_LEAVES : Blocks.BIRCH_LEAVES)
                .getDefaultState().with(LeavesBlock.PERSISTENT, true);
        int alto = 4 + azar.nextInt(2);
        for (int dx = -2; dx <= 2; dx++)
            for (int dy = -1; dy <= 2; dy++)
                for (int dz = -2; dz <= 2; dz++)
                    if (dx * dx + dy * dy * 2 + dz * dz <= 5) poner(w, tx + dx, LOBBY_Y + 1 + alto + dy, tz + dz, hojas);
        for (int y = 1; y <= alto; y++) poner(w, tx, LOBBY_Y + y, tz, tronco);
    }

    private void construirLobby() {
        ServerWorld w = mundo();
        if (w == null) return;
        final int R = R_LOBBY, Y = LOBBY_Y;
        if (w.getBlockState(lb(0, Y - 5, 0)).isOf(Blocks.GILDED_BLACKSTONE)) return;
        limpiarLobbyViejo(w);
        Random az = new Random(4242);
        Block[] flores = {Blocks.DANDELION, Blocks.POPPY, Blocks.CORNFLOWER, Blocks.PINK_TULIP, Blocks.ALLIUM,
                Blocks.OXEYE_DAISY, Blocks.AZURE_BLUET, Blocks.RED_TULIP};
        List<int[]> macizos = new ArrayList<>();
        for (int i = 0; i < 18; i++) {
            double a = az.nextDouble() * Math.PI * 2, d = 12 + az.nextDouble() * 12;
            macizos.add(new int[]{(int) (Math.cos(a) * d), (int) (Math.sin(a) * d), az.nextInt(flores.length)});
        }
        int[][] pergolas = {{13, 6}, {-13, -6}, {6, -13}, {-6, 13}};
        int[][] estanques = {{15, 15}, {-15, -15}};

        for (int x = -R; x <= R; x++)
            for (int z = -R; z <= R; z++) {
                double d = Math.hypot(x, z);
                if (d > R) continue;
                boolean puertaEste = x > 0 && Math.abs(z) <= 3;
                boolean estanque = false;
                for (int[] e : estanques) if (Math.hypot(x - e[0], z - e[1]) <= 3.2) estanque = true;
                Block piso, base = Blocks.DEEPSLATE_TILES;
                if (d <= 2.6) piso = Blocks.WATER;
                else if (d <= 3.6) piso = Blocks.QUARTZ_BLOCK;
                else if (d <= 7) {
                    int sector = (int) Math.floor((Math.atan2(z, x) + Math.PI) / (Math.PI / 8));
                    piso = sector % 2 == 0 ? Blocks.SMOOTH_QUARTZ : Blocks.POLISHED_DIORITE;
                } else if (d <= 8) piso = Blocks.GOLD_BLOCK;
                else if (d <= 10) piso = Blocks.POLISHED_BLACKSTONE;
                else if (d > R - 2) piso = (x + z) % 5 == 0 ? Blocks.SEA_LANTERN : Blocks.QUARTZ_BLOCK;
                else if (estanque) piso = Blocks.WATER;
                else if (Math.abs(x) <= 2 || Math.abs(z) <= 2) piso = Blocks.STONE_BRICKS;
                else {
                    piso = Blocks.GRASS_BLOCK;
                    base = Blocks.DIRT;
                }
                poner(w, x, Y, z, piso);
                poner(w, x, Y - 1, z, estanque ? Blocks.CLAY : base);
                int fondo = (int) ((R - d) * 0.5) + 2;
                for (int k = 2; k <= fondo; k++)
                    poner(w, x, Y - k, z, ((x * 31 + z * 17 + k) % 25 == 0) ? Blocks.AMETHYST_BLOCK
                            : ((x + z + k) % 3 == 0 ? Blocks.DEEPSLATE : Blocks.TUFF));
                if (piso == Blocks.GRASS_BLOCK) {
                    Block flor = null;
                    for (int[] m : macizos)
                        if (Math.hypot(x - m[0], z - m[1]) < 2.3 && az.nextInt(100) < 70) flor = flores[m[2]];
                    if (flor == null && az.nextInt(100) < 8) flor = Blocks.SHORT_GRASS;
                    if (flor != null) poner(w, x, Y + 1, z, flor);
                }
                if (piso == Blocks.WATER && estanque && az.nextInt(4) == 0 && d > 10) poner(w, x, Y + 1, z, Blocks.LILY_PAD);
                if (d > R - 2 && !puertaEste) poner(w, x, Y + 1, z, Blocks.QUARTZ_SLAB);
                if (d > R - 1 && !puertaEste)
                    for (int y = 2; y <= 14; y++) poner(w, x, Y + y, z, Blocks.BARRIER);
            }

        // Fuente central y faro
        for (int x = -4; x <= 4; x++)
            for (int z = -4; z <= 4; z++) {
                double d = Math.hypot(x, z);
                if (d > 2.6 && d <= 3.6) poner(w, x, Y + 1, z, Blocks.QUARTZ_BLOCK);
            }
        for (int x = -1; x <= 1; x++)
            for (int z = -1; z <= 1; z++) poner(w, x, Y - 1, z, Blocks.IRON_BLOCK);
        poner(w, 0, Y, 0, Blocks.BEACON);
        for (int sx : new int[]{-6, 6})
            for (int sz : new int[]{-6, 6}) {
                for (int y = 1; y <= 4; y++) poner(w, sx, Y + y, sz, Blocks.QUARTZ_PILLAR);
                poner(w, sx, Y + 5, sz, Blocks.SEA_LANTERN);
            }

        // Pérgolas con banco y mesa
        for (int[] pg : pergolas) {
            for (int dx = -2; dx <= 2; dx++)
                for (int dz = -2; dz <= 2; dz++) {
                    poner(w, pg[0] + dx, Y, pg[1] + dz, Blocks.OAK_PLANKS);
                    poner(w, pg[0] + dx, Y + 5, pg[1] + dz, Blocks.OAK_SLAB);
                }
            for (int sx : new int[]{-2, 2})
                for (int sz : new int[]{-2, 2})
                    for (int y = 1; y <= 4; y++) poner(w, pg[0] + sx, Y + y, pg[1] + sz, Blocks.STRIPPED_OAK_LOG);
            poner(w, pg[0], Y + 4, pg[1], Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true));
            poner(w, pg[0] - 1, Y + 1, pg[1], Blocks.OAK_STAIRS);
            poner(w, pg[0] + 1, Y + 1, pg[1], Blocks.OAK_STAIRS);
            poner(w, pg[0], Y + 1, pg[1], Blocks.OAK_FENCE);
            poner(w, pg[0], Y + 2, pg[1], Blocks.OAK_PRESSURE_PLATE);
        }

        // Podio del ranking (al norte)
        int[][] escalones = {{0, 3}, {-3, 2}, {3, 1}};
        Block[] cimas = {Blocks.GOLD_BLOCK, Blocks.IRON_BLOCK, Blocks.COPPER_BLOCK};
        for (int i = 0; i < 3; i++)
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -20; dz <= -18; dz++)
                    for (int h = 1; h <= escalones[i][1]; h++)
                        poner(w, escalones[i][0] + dx, Y + h, dz, h == escalones[i][1] ? cimas[i] : Blocks.QUARTZ_BLOCK);

        // Farolas
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6 + Math.PI / 12;
            int fx = (int) Math.round(Math.cos(a) * 11.5), fz = (int) Math.round(Math.sin(a) * 11.5);
            if (Math.abs(fx) <= 3 || Math.abs(fz) <= 3) continue;
            for (int y = 1; y <= 3; y++) poner(w, fx, Y + y, fz, Blocks.OAK_FENCE);
            poner(w, fx, Y + 4, fz, Blocks.LANTERN);
        }

        // Árboles (evitando caminos, pérgolas, estanques y podio)
        for (int intento = 0, n = 0; intento < 400 && n < 18; intento++) {
            double a = az.nextDouble() * Math.PI * 2, d = 13 + az.nextDouble() * 11;
            int tx = (int) (Math.cos(a) * d), tz = (int) (Math.sin(a) * d);
            if (Math.abs(tx) <= 4 || Math.abs(tz) <= 4) continue;
            boolean choca = Math.hypot(tx, tz + 19) < 6;
            for (int[] pg : pergolas) if (Math.hypot(tx - pg[0], tz - pg[1]) < 6) choca = true;
            for (int[] e : estanques) if (Math.hypot(tx - e[0], tz - e[1]) < 6) choca = true;
            if (choca) continue;
            arbolLobby(w, tx, tz, n % 3);
            n++;
        }

        // Arcos de entrada
        int[][] dirs = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
        for (int[] u : dirs) {
            int cx = u[0] * 25, cz = u[1] * 25, px = -u[1], pz = u[0];
            for (int t : new int[]{-4, 4})
                for (int y = 1; y <= 6; y++) poner(w, cx + px * t, Y + y, cz + pz * t, Blocks.QUARTZ_PILLAR);
            for (int t = -4; t <= 4; t++)
                poner(w, cx + px * t, Y + 7, cz + pz * t,
                        Math.abs(t) == 4 || t == 0 ? Blocks.CHISELED_QUARTZ_BLOCK : Blocks.QUARTZ_SLAB);
            poner(w, cx, Y + 6, cz, Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true));
        }

        // Puente al parkour
        for (int x = R - 2; x <= 31; x++)
            for (int z = -2; z <= 2; z++) {
                poner(w, x, Y, z, x % 4 == 0 ? Blocks.SEA_LANTERN : Blocks.QUARTZ_BLOCK);
                if (Math.abs(z) == 2 && x > R) poner(w, x, Y + 1, z, Blocks.OAK_FENCE);
            }

        // Parkour
        Block[] colores = {Blocks.WHITE_CONCRETE, Blocks.LIGHT_BLUE_CONCRETE, Blocks.CYAN_CONCRETE, Blocks.LIME_CONCRETE,
                Blocks.YELLOW_CONCRETE, Blocks.ORANGE_CONCRETE, Blocks.PINK_CONCRETE, Blocks.MAGENTA_CONCRETE};
        for (int i = 0; i < parkour.size(); i++) {
            int[] a = parkour.get(i);
            int py = Y + a[1];
            switch (a[3]) {
                case 1 -> {
                    for (int dx = -1; dx <= 1; dx++)
                        for (int dz = -1; dz <= 1; dz++) poner(w, a[0] + dx, py, a[2] + dz, Blocks.EMERALD_BLOCK);
                    poner(w, a[0], py, a[2], Blocks.GOLD_BLOCK);
                }
                case 2 -> {
                    for (int dx = -2; dx <= 2; dx++)
                        for (int dz = -2; dz <= 2; dz++) poner(w, a[0] + dx, py, a[2] + dz, Blocks.GOLD_BLOCK);
                    for (int sx : new int[]{-2, 2})
                        for (int sz : new int[]{-2, 2}) {
                            for (int y = 1; y <= 3; y++) poner(w, a[0] + sx, py + y, a[2] + sz, Blocks.QUARTZ_PILLAR);
                            poner(w, a[0] + sx, py + 4, a[2] + sz, Blocks.SEA_LANTERN);
                        }
                    poner(w, a[0], py + 1, a[2], Blocks.BEACON);
                    poner(w, a[0], py - 1, a[2], Blocks.IRON_BLOCK);
                }
                case 3 -> {
                    poner(w, a[0], py, a[2], Blocks.BLUE_ICE);
                    poner(w, a[0] + 1, py, a[2], Blocks.BLUE_ICE);
                }
                case 4 -> poner(w, a[0], py, a[2], Blocks.SLIME_BLOCK);
                case 5 -> poner(w, a[0], py, a[2], i % 2 == 0 ? Blocks.LIGHT_BLUE_STAINED_GLASS : Blocks.PINK_STAINED_GLASS);
                case 6 -> {
                    poner(w, a[0], py, a[2], i % 2 == 0 ? Blocks.QUARTZ_BLOCK : Blocks.GOLD_BLOCK);
                    poner(w, a[0] + 1, py, a[2], i % 2 == 0 ? Blocks.QUARTZ_BLOCK : Blocks.GOLD_BLOCK);
                }
                default -> poner(w, a[0], py, a[2], colores[i % colores.length]);
            }
        }
        for (int[] t : torres) {
            for (int y = 0; y <= 7; y++) poner(w, t[0] + 3, Y + t[1] + y, t[2], Blocks.STONE_BRICKS);
            for (int y = 1; y <= 7; y++)
                poner(w, t[0] + 2, Y + t[1] + y, t[2], Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, Direction.WEST));
        }
        poner(w, 0, Y - 5, 0, Blocks.GILDED_BLACKSTONE);
        holosPendientes = true;
    }

    // ---------------- Hologramas (text_display) ----------------

    private void cmd(String c) {
        try {
            server.getCommandManager().executeWithPrefix(server.getCommandSource().withSilent(), c);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static String parte(String texto, String color, boolean negrita) {
        String t = texto.replaceAll("[\\\\'\"§]", "");
        return "{\"text\":\"" + t + "\",\"color\":\"" + color + "\",\"bold\":" + negrita + "}";
    }

    private static final String NL = "{\"text\":\"\\\\n\"}";

    private static String unir(String... partes) {
        return "[" + String.join(",", partes) + "]";
    }

    private void holo(String tag, double x, double y, double z, double escala, String json) {
        String e = String.format(Locale.ROOT, "%.1f", escala);
        cmd("execute in " + ArenaPvp.ID + ":arena run summon minecraft:text_display "
                + String.format(Locale.ROOT, "%.1f %.1f %.1f", LOBBY_X + x, y, LOBBY_Z + z)
                + " {Tags:[\"arenapvp_holo\",\"" + tag + "\"],billboard:\"center\",line_width:220,background:1073741824,text:'" + json
                + "',transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:["
                + e + "f," + e + "f," + e + "f]}}");
    }

    private void holoTexto(String tag, String json) {
        cmd("execute in " + ArenaPvp.ID + ":arena as @e[type=minecraft:text_display,tag=" + tag
                + ",limit=1] run data modify entity @s text set value '" + json + "'");
    }

    private void crearHolos() {
        cmd("execute in " + ArenaPvp.ID + ":arena run kill @e[type=minecraft:text_display,tag=arenapvp_holo]");
        holo("arenapvp_titulo", 0, LOBBY_Y + 11, 0, 3.0,
                unir(parte("⚔ ARENA CAOS ⚔", "gold", true), NL, parte("Elige tu modo y pelea", "gray", false)));
        holo("arenapvp_mapa", 0, LOBBY_Y + 5.5, 17, 1.6, unir(parte("PRÓXIMO MAPA", "yellow", true)));
        holo("arenapvp_ranking", 0, LOBBY_Y + 7, -19, 1.5, unir(parte("MEJORES JUGADORES", "gold", true)));
        holo("arenapvp_parkour", 31, LOBBY_Y + 4, 0, 1.8,
                unir(parte("PARKOUR", "aqua", true), NL, parte("Llega a la meta dorada", "gray", false)));
        holoMapaPrev = "";
        holoRankPrev = "";
    }

    private void actualizarHolos(String siguiente, String situacion) {
        String mapa = siguiente + "|" + situacion;
        if (!mapa.equals(holoMapaPrev)) {
            holoMapaPrev = mapa;
            holoTexto("arenapvp_mapa", unir(parte("PRÓXIMO MAPA", "yellow", true), NL,
                    parte(siguiente, "white", true), NL, parte(situacion.replaceAll("§.", ""), "gray", false)));
        }
        List<Estadisticas.Reg> top = stats.top(5);
        StringBuilder sb = new StringBuilder();
        List<String> partes = new ArrayList<>();
        partes.add(parte("MEJORES JUGADORES", "gold", true));
        String[] medallas = {"yellow", "white", "gold", "gray", "gray"};
        for (int i = 0; i < top.size(); i++) {
            Estadisticas.Reg r = top.get(i);
            partes.add(NL);
            partes.add(parte((i + 1) + ". " + r.nombre + "  " + r.victorias + " victorias · " + r.bajas + " bajas", medallas[i], i == 0));
            sb.append(r.nombre).append(r.victorias).append(r.bajas);
        }
        if (top.isEmpty()) {
            partes.add(NL);
            partes.add(parte("Aún no hay partidas", "gray", false));
        }
        if (!sb.toString().equals(holoRankPrev)) {
            holoRankPrev = sb.toString();
            holoTexto("arenapvp_ranking", "[" + String.join(",", partes) + "]");
        }
    }

    // ---------------- Parkour ----------------

    private static String tiempo(int t) {
        return String.format(Locale.ROOT, "%d:%02d.%d", t / 1200, (t / 20) % 60, (t % 20) / 2);
    }

    /** Rescata a quien cae, y gestiona el cronómetro, los checkpoints y la meta. Se llama cada tick. */
    private void vigilarLobby() {
        ServerWorld w = mundo();
        int totalPuntos = 0;
        for (int[] a : parkour) if (a[3] == 1 || a[3] == 2) totalPuntos++;
        for (ServerPlayerEntity p : w.getPlayers()) {
            if (vivos.contains(p.getUuid())) continue;
            double y = p.getY(), rx = p.getX() - LOBBY_X, rz = p.getZ() - LOBBY_Z;
            if (y < LOBBY_Y - 60 || y > LOBBY_Y + 80 || Math.abs(rz) > 80 || rx < -80 || rx > 300) continue;
            UUID u = p.getUuid();
            boolean enParkour = rx > R_LOBBY - 2;
            if (y < LOBBY_Y - 6) {
                if (p.interactionManager.getGameMode() != GameMode.ADVENTURE) continue;
                if (enParkour) {
                    int[] c = parkour.get(Math.min(progreso.getOrDefault(u, 0), parkour.size() - 1));
                    p.teleport(w, LOBBY_X + c[0] + 0.5, LOBBY_Y + c[1] + 1, LOBBY_Z + c[2] + 0.5, -90, 0);
                } else {
                    p.teleport(w, LOBBY_X + 0.5, LOBBY_Y + 1, LOBBY_Z + 7.5, 180, 0);
                }
                p.fallDistance = 0;
                p.setVelocity(0, 0, 0);
                p.velocityModified = true;
                continue;
            }
            if (!enParkour) {
                inicioParkour.remove(u);
                continue;
            }
            int ahora = server.getTicks();
            if (rx > 34 && !inicioParkour.containsKey(u)) inicioParkour.put(u, ahora);
            int actual = progreso.getOrDefault(u, 0);
            if (ticks % 4 == 0 && inicioParkour.containsKey(u)) {
                int hechos = 0;
                for (int j = 0; j <= actual; j++) if (parkour.get(j)[3] == 1 || parkour.get(j)[3] == 2) hechos++;
                p.sendMessage(Text.literal("§b⏱ " + tiempo(ahora - inicioParkour.get(u)) + " §8│ §7checkpoint §f" + hechos
                        + "§7/§f" + totalPuntos), true);
            }
            if (ticks % 5 != 0) continue;
            for (int j = parkour.size() - 1; j > actual; j--) {
                int[] a = parkour.get(j);
                if (a[3] != 1 && a[3] != 2) continue;
                double r = a[3] == 2 ? 3 : 2.2;
                if (Math.abs(rx - (a[0] + 0.5)) > r || Math.abs(rz - (a[2] + 0.5)) > r) continue;
                if (y < LOBBY_Y + a[1] || y > LOBBY_Y + a[1] + 2.5) continue;
                if (a[3] == 2) {
                    int t = ahora - inicioParkour.getOrDefault(u, ahora);
                    boolean record = t < mejorParkour.getOrDefault(u, Integer.MAX_VALUE);
                    if (record) mejorParkour.put(u, t);
                    titulo(List.of(p), "§a§l¡PARKOUR COMPLETADO!", "§f" + tiempo(t) + (record ? " §6· ¡tu mejor tiempo!" : ""));
                    anunciar("§b" + p.getName().getString() + " §fcompletó el parkour en §e" + tiempo(t));
                    w.spawnParticles(ParticleTypes.FIREWORK, p.getX(), p.getY() + 1, p.getZ(), 60, 1, 1, 1, 0.15);
                    progreso.remove(u);
                    inicioParkour.remove(u);
                    p.teleport(w, LOBBY_X + 0.5, LOBBY_Y + 1, LOBBY_Z + 7.5, 180, 0);
                } else {
                    progreso.put(u, j);
                    p.sendMessage(Text.literal("§a✔ Checkpoint guardado"), true);
                    w.spawnParticles(ParticleTypes.HAPPY_VILLAGER, p.getX(), p.getY() + 1, p.getZ(), 12, 0.5, 0.5, 0.5, 0);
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
        for (ServerPlayerEntity p : mundo().getPlayers()) if (p.getY() >= LOBBY_Y - 50) enLobby++;
        if (enLobby > 0 && holosPendientes) {
            holosPendientes = false;
            crearHolos();
        }
        boolean hayArena = arena != null && (estado == Estado.LISTA || estado == Estado.GENERANDO);
        String siguiente = hayArena ? arena.nombre : nombreProx();
        String situacion = switch (estado) {
            case GENERANDO -> "§6Construyendo...";
            case LISTA -> auto ? (autoTicks > 0 ? "§eInicia en " + (autoTicks / SEG + 1) + " s" : "§aLista · faltan jugadores (2)") : "§aLista · /arena iniciar";
            case BORRANDO -> "§7Limpiando arena...";
            case CUENTA, PELEA, FINAL -> "§cPartida en curso";
            default -> "§7Esperando · /arena generar";
        };
        if (enLobby > 0) actualizarHolos(siguiente, situacion);
        if (enLobby == 0 || !fueraDePelea) {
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
        lineaLobby(14, "§8━━━━━━━━━━━━━━");
        lineaLobby(13, "§e§lSIGUIENTE MAPA");
        lineaLobby(12, "§f" + siguiente);
        lineaLobby(11, " ");
        lineaLobby(10, situacion);
        lineaLobby(9, "  ");
        lineaLobby(8, "§6§lRANKING §7(online)");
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

    private void crearTabla() {
        var marcador = server.getScoreboard();
        var vieja = marcador.getNullableObjective("arenapvp");
        if (vieja != null) marcador.removeObjective(vieja);
        tablaAnterior = marcador.getObjectiveForSlot(ScoreboardDisplaySlot.SIDEBAR);
        tabla = marcador.addObjective("arenapvp", ScoreboardCriterion.DUMMY, Text.literal("§6§l✦ ARENA CAOS ✦"),
                ScoreboardCriterion.RenderType.INTEGER, false, null);
        marcador.setObjectiveSlot(ScoreboardDisplaySlot.SIDEBAR, tabla);
    }

    private void linea(int orden, String texto) {
        ScoreAccess s = server.getScoreboard().getOrCreateScore(ScoreHolder.fromName("arena_l" + orden), tabla);
        s.setScore(orden);
        s.setDisplayText(Text.literal(texto));
        s.setNumberFormat(BlankNumberFormat.INSTANCE);
    }

    private String blanco(int n) {
        return " ".repeat(n + 1);
    }

    private static String reloj(int segundos) {
        return String.format(Locale.ROOT, "%d:%02d", segundos / 60, segundos % 60);
    }

    private String estadoBandera(int e) {
        return portador[e] != null ? "§c⚑ robada" : "§a⚑ en base";
    }

    private String marcadorCTF() {
        StringBuilder sb = new StringBuilder();
        for (int e = 0; e < nEquipos; e++) {
            if (e > 0) sb.append(" §8- ");
            sb.append(COLEQ[e]).append("■ ").append(capturas[e]);
        }
        return sb.toString();
    }

    private void actualizarInterfaz() {
        if (tabla == null || estado != Estado.PELEA) return;
        int seg = ticks / SEG;
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            barra.addPlayer(p);
            barraEvento.addPlayer(p);
        }
        int limite = arena.ctf ? 480 : 300;
        int quedan = Math.max(0, limite - seg);
        int falta = Math.max(0, (proximoEvento - ticks) / SEG);
        barraEvento.setVisible(true);
        barraEvento.setPercent(Math.min(1f, falta / 20f));
        barra.setPercent(quedan / (float) limite);
        linea(14, "§8━━━━━━━━━━━━━━");
        linea(13, "§e§l" + arena.nombre);
        if (arena.ctf) {
            barra.setName(Text.literal("§c⏱ " + reloj(quedan) + "  §8│  " + marcadorCTF() + "  §8│  §7primero a §f" + META_CTF));
            linea(12, "§7Primero a §f" + META_CTF + " §7capturas");
            linea(11, " ");
            for (int e = 0; e < 4; e++)
                linea(10 - e, e < nEquipos ? COLEQ[e] + "■ §f" + NOMEQ[e] + " §e" + capturas[e] + " " + estadoBandera(e) : blanco(e));
            linea(6, "  ");
            linea(5, "§fEvento: §d" + falta + " s");
            linea(4, "§fTiempo: §e" + reloj(quedan));
            linea(3, "   ");
            List<ServerPlayerEntity> top = conectados();
            top.sort(Comparator.comparingInt((ServerPlayerEntity p) -> bajas.getOrDefault(p.getUuid(), 0)).reversed());
            linea(2, top.isEmpty() ? blanco(7) : "§6★ §f" + top.get(0).getName().getString() + " §e" + bajas.getOrDefault(top.get(0).getUuid(), 0));
            linea(1, "§7Mejor en bajas");
            return;
        }
        barra.setName(Text.literal(String.format(Locale.ROOT, "§c⏱ %s  §8│  §a♥ Vivos: %d/%d  §8│  §b◎ Zona: %d m",
                reloj(quedan), vivos.size(), iniciales, (int) zona)));
        linea(12, "§7Modo: §f" + (arena.islas ? "Islas PvP" : "Arena"));
        linea(11, " ");
        linea(10, "§fVivos: §a" + vivos.size() + "§7/" + iniciales);
        linea(9, "§fZona: §b" + (int) zona + " m" + (zona < arena.radio - 1 ? " §c▼" : ""));
        linea(8, "§fEvento: §d" + falta + " s");
        linea(7, "  ");
        linea(6, "§6§lTOP BAJAS");
        List<ServerPlayerEntity> top = conectados();
        top.sort(Comparator.comparingInt((ServerPlayerEntity p) -> bajas.getOrDefault(p.getUuid(), 0)).reversed());
        for (int i = 0; i < 4; i++) {
            if (i < top.size()) {
                ServerPlayerEntity p = top.get(i);
                linea(5 - i, (vivos.contains(p.getUuid()) ? "§a" : "§8§m") + p.getName().getString()
                        + " §f" + bajas.getOrDefault(p.getUuid(), 0));
            } else {
                linea(5 - i, blanco(i + 8));
            }
        }
    }

    private void quitarInterfaz() {
        barra.clearPlayers();
        barraEvento.clearPlayers();
        var marcador = server.getScoreboard();
        for (var t : equiposSb) marcador.removeTeam(t);
        equiposSb.clear();
        if (tabla != null) {
            marcador.removeObjective(tabla);
            if (tablaAnterior != null) marcador.setObjectiveSlot(ScoreboardDisplaySlot.SIDEBAR, tablaAnterior);
            tabla = null;
        }
    }

    /** Muro de tormenta: polvo de colores, chispas y relámpagos decorativos. */
    private void dibujarZona(ServerPlayerEntity p) {
        DustParticleEffect color = ticks >= 240 * SEG ? ROJO : zona < arena.radio - 1 ? VIOLETA : AZUL;
        double centro = Math.atan2(p.getZ(), p.getX());
        double paso = 2.2 / Math.max(zona, 6);
        for (int i = -14; i <= 14; i++) {
            double a = centro + i * paso;
            double x = Math.cos(a) * zona, z = Math.sin(a) * zona;
            for (int h = -4; h <= 20; h += 4)
                mundo().spawnParticles(p, color, true, x, p.getY() + h + azar.nextInt(3), z, 1, 0.2, 0.3, 0.2, 0);
            if (azar.nextInt(7) == 0)
                mundo().spawnParticles(p, ParticleTypes.ELECTRIC_SPARK, true, x, p.getY() + azar.nextInt(14), z, 2, 0.3, 1, 0.3, 0.1);
        }
    }

    private void relampagoEnZona(ServerPlayerEntity p) {
        double a = Math.atan2(p.getZ(), p.getX()) + (azar.nextDouble() - 0.5) * 1.2;
        LightningEntity rayo = EntityType.LIGHTNING_BOLT.create(mundo());
        if (rayo == null) return;
        rayo.setCosmetic(true);
        rayo.refreshPositionAfterTeleport(Math.cos(a) * zona, p.getY(), Math.sin(a) * zona);
        mundo().spawnEntity(rayo);
    }

    // ---------------- Captura la bandera ----------------

    private static final int META_CTF = 3;
    private static final Formatting[] COLEQ = {Formatting.RED, Formatting.BLUE, Formatting.GREEN, Formatting.YELLOW};
    private static final String[] NOMEQ = {"Rojo", "Azul", "Verde", "Amarillo"};
    private static final int[] TINTE = {0xC62828, 0x1E56D6, 0x2E9E3B, 0xE8C514};
    private static final net.minecraft.item.Item[] BANNERES = {Items.RED_BANNER, Items.BLUE_BANNER, Items.GREEN_BANNER, Items.YELLOW_BANNER};
    private static final net.minecraft.entity.EquipmentSlot[] RANURAS = {net.minecraft.entity.EquipmentSlot.HEAD,
            net.minecraft.entity.EquipmentSlot.CHEST, net.minecraft.entity.EquipmentSlot.LEGS, net.minecraft.entity.EquipmentSlot.FEET};
    private static final DustParticleEffect AZUL = new DustParticleEffect(new Vector3f(0.2f, 0.6f, 1f), 2f);
    private static final DustParticleEffect VIOLETA = new DustParticleEffect(new Vector3f(0.6f, 0.1f, 0.95f), 2f);
    private static final DustParticleEffect ROJO = new DustParticleEffect(new Vector3f(1f, 0.1f, 0.1f), 2f);

    private int nEquipos;
    private final int[] capturas = new int[4];
    private final UUID[] portador = new UUID[4];
    private final boolean[] enBase = new boolean[4];
    private final Map<UUID, Integer> equipoDe = new HashMap<>();
    private final List<net.minecraft.scoreboard.Team> equiposSb = new ArrayList<>();

    private void prepararCTF() {
        Arrays.fill(capturas, 0);
        Arrays.fill(portador, null);
        Arrays.fill(enBase, false);
        var sb = server.getScoreboard();
        equiposSb.clear();
        for (int e = 0; e < nEquipos; e++) {
            String nombre = "arenapvp_eq" + e;
            var t = sb.getTeam(nombre);
            if (t == null) t = sb.addTeam(nombre);
            t.setColor(COLEQ[e]);
            t.setFriendlyFireAllowed(false);
            t.setDisplayName(Text.literal(NOMEQ[e]));
            equiposSb.add(t);
            enBase[e] = true;
            arena.ponerBandera(mundo(), e);
        }
        for (int e = nEquipos; e < 4; e++) arena.quitarBandera(mundo(), e);
        for (Map.Entry<UUID, Integer> en : equipoDe.entrySet()) {
            ServerPlayerEntity p = server.getPlayerManager().getPlayer(en.getKey());
            if (p != null) sb.addScoreHolderToTeam(p.getNameForScoreboard(), equiposSb.get(en.getValue()));
        }
    }

    private void equiparCTF(ServerPlayerEntity p) {
        int e = equipoDe.getOrDefault(p.getUuid(), 0);
        ItemStack[] armadura = Armas.armaduraEquipo(TINTE[e]);
        for (int i = 0; i < 4; i++) p.equipStack(RANURAS[i], armadura[i]);
        p.getInventory().insertStack(Armas.arma(mundo()));
        p.getInventory().insertStack(new ItemStack(Items.BOW));
        p.getInventory().insertStack(new ItemStack(Items.ARROW, 24));
        p.getInventory().insertStack(new ItemStack(Items.COOKED_BEEF, 8));
        p.getInventory().insertStack(new ItemStack(Items.OAK_PLANKS, 32));
        p.getInventory().insertStack(Armas.movimiento());
        p.getInventory().insertStack(Armas.utilX());
    }

    private boolean cerca(ServerPlayerEntity p, int[] b, double r) {
        return Math.abs(p.getX() - (b[0] + 0.5)) <= r && Math.abs(p.getZ() - (b[2] + 0.5)) <= r
                && p.getY() >= b[1] && p.getY() <= b[1] + 4;
    }

    private int bandera(ServerPlayerEntity p) {
        for (int k = 0; k < nEquipos; k++) if (p.getUuid().equals(portador[k])) return k;
        return -1;
    }

    private void soltarBandera(ServerPlayerEntity p) {
        int k = bandera(p);
        if (k < 0) return;
        portador[k] = null;
        enBase[k] = true;
        arena.ponerBandera(mundo(), k);
        p.removeStatusEffect(StatusEffects.GLOWING);
        p.removeStatusEffect(StatusEffects.SLOWNESS);
        int e = equipoDe.getOrDefault(p.getUuid(), 0);
        p.equipStack(RANURAS[0], Armas.armaduraEquipo(TINTE[e])[0]);
    }

    private void robar(ServerPlayerEntity p, int e, int k) {
        portador[k] = p.getUuid();
        enBase[k] = false;
        arena.quitarBandera(mundo(), k);
        p.equipStack(RANURAS[0], new ItemStack(BANNERES[k]));
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 20 * 600, 0, false, false));
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 20 * 600, 0, false, false));
        titulo(conectados(), COLEQ[e] + "§l¡BANDERA ROBADA!", "§f" + p.getName().getString() + " tiene la bandera " + COLEQ[k] + NOMEQ[k].toLowerCase());
        sonar(SoundEvents.ENTITY_ENDER_DRAGON_GROWL, 1.2f);
    }

    private void capturar(ServerPlayerEntity p, int e, int k) {
        soltarBandera(p);
        capturas[e]++;
        mundo().spawnParticles(ParticleTypes.FIREWORK, p.getX(), p.getY() + 1, p.getZ(), 80, 1.5, 1.5, 1.5, 0.2);
        titulo(conectados(), COLEQ[e] + "§l¡PUNTO PARA " + NOMEQ[e].toUpperCase() + "!",
                "§f" + p.getName().getString() + " capturó · " + marcadorCTF());
        sonar(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f);
        if (capturas[e] >= META_CTF) terminarCTF(e);
    }

    private void muerteCTF(ServerPlayerEntity p, ServerPlayerEntity asesino) {
        UUID u = p.getUuid();
        int e = equipoDe.getOrDefault(u, 0);
        if (bandera(p) >= 0) {
            anunciar("§e" + p.getName().getString() + " §fperdió la bandera, vuelve a su base");
            soltarBandera(p);
        }
        if (asesino != null && asesino != p) {
            bajas.merge(asesino.getUuid(), 1, Integer::sum);
            asesino.heal(4);
            titulo(List.of(asesino), "", "§a+1 baja · §f" + p.getName().getString());
        }
        p.getInventory().clear();
        p.clearStatusEffects();
        p.extinguish();
        p.setHealth(p.getMaxHealth());
        p.getHungerManager().setFoodLevel(20);
        p.fallDistance = 0;
        Eventos.restaurarAtributos(p);
        int[] sp = arena.spawnsEquipo.get(e).get(azar.nextInt(4));
        p.teleport(mundo(), sp[0] + 0.5, sp[1], sp[2] + 0.5, (float) Math.toDegrees(Math.atan2(sp[0], -sp[2])), 0);
        equiparCTF(p);
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 5 * SEG, 4));
        titulo(List.of(p), "§c§l¡CAÍSTE!", "§7Vuelves a tu base");
    }

    private void abandonarCTF(ServerPlayerEntity p) {
        soltarBandera(p);
        vivos.remove(p.getUuid());
        p.getInventory().clear();
        p.changeGameMode(GameMode.SPECTATOR);
        p.teleport(mundo(), 0.5, 95, 0.5, 0, 60);
        if (vivos.isEmpty() && estado == Estado.PELEA) terminarCTF(-1);
    }

    private int equipoLider() {
        int mejor = -1;
        boolean empate = false;
        for (int e = 0; e < nEquipos; e++) {
            if (mejor < 0 || capturas[e] > capturas[mejor]) {
                mejor = e;
                empate = false;
            } else if (capturas[e] == capturas[mejor]) empate = true;
        }
        return empate ? -1 : mejor;
    }

    private void terminarCTF(int ganador) {
        estado = Estado.FINAL;
        ticks = 0;
        quitarEventos();
        for (ServerPlayerEntity p : conectados()) {
            stats.de(p).bajas += bajas.getOrDefault(p.getUuid(), 0);
            soltarBandera(p);
            p.removeStatusEffect(StatusEffects.GLOWING);
        }
        if (ganador >= 0)
            for (ServerPlayerEntity p : conectados())
                if (equipoDe.getOrDefault(p.getUuid(), -1) == ganador) stats.de(p).victorias++;
        stats.guardar();
        titulo(server.getPlayerManager().getPlayerList(),
                ganador >= 0 ? COLEQ[ganador] + "§l🏆 EQUIPO " + NOMEQ[ganador].toUpperCase() : "§7§lEMPATE", "§e" + marcadorCTF());
        sonar(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f);
        for (ServerPlayerEntity p : conectados()) {
            if (equipoDe.getOrDefault(p.getUuid(), -1) == ganador) {
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 40 * SEG, 4));
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 40 * SEG, 0));
            } else {
                p.changeGameMode(GameMode.SPECTATOR);
            }
        }
    }

    private void eventosTick() {
        if (ticks >= proximoEvento) {
            lanzar(Eventos.azar(azar));
            if (azar.nextInt(5) == 0) lanzar(Eventos.azar(azar));
            proximoEvento = ticks + (12 + azar.nextInt(10)) * SEG;
        }
        for (Iterator<Activo> it = activos.iterator(); it.hasNext(); ) {
            Activo a = it.next();
            if (ticks >= a.fin()) {
                a.evento().terminar().accept(this);
                it.remove();
            }
        }
    }

    private void peleaCTF() {
        for (ServerPlayerEntity p : conectados()) {
            UUID u = p.getUuid();
            if (!vivos.contains(u)) continue;
            if (p.getServerWorld() != mundo() || p.getY() < 30) {
                muerteCTF(p, null);
                continue;
            }
            int e = equipoDe.getOrDefault(u, 0);
            if (ticks % 2 == 0) {
                int llevo = bandera(p);
                if (llevo >= 0) {
                    if (enBase[e] && cerca(p, arena.bases.get(e), 3.5)) {
                        capturar(p, e, llevo);
                        if (estado != Estado.PELEA) return;
                    }
                } else {
                    for (int k = 0; k < nEquipos; k++) {
                        if (k == e || !enBase[k] || portador[k] != null) continue;
                        if (cerca(p, arena.bases.get(k), 2.5)) {
                            robar(p, e, k);
                            break;
                        }
                    }
                }
            }
            if (ticks % 5 == 0) {
                int llevo = bandera(p);
                String texto;
                if (llevo >= 0) {
                    int[] b = arena.bases.get(e);
                    texto = enBase[e] ? "§6⚑ Llevas la bandera §f→ llévala a tu base §7(" + (int) Math.hypot(p.getX() - b[0], p.getZ() - b[2]) + " m)"
                            : "§c⚑ Tu bandera fue robada, recupérala para poder capturar";
                } else {
                    double mejor = 1e9;
                    for (int k = 0; k < nEquipos; k++) {
                        if (k == e) continue;
                        int[] b = arena.bases.get(k);
                        mejor = Math.min(mejor, Math.hypot(p.getX() - b[0], p.getZ() - b[2]));
                    }
                    texto = COLEQ[e] + "■ " + NOMEQ[e] + " §8│ §e⚑ bandera enemiga a §f" + (int) mejor + " m §8│ §e⚔ " + bajas.getOrDefault(u, 0);
                }
                p.sendMessage(Text.literal(texto), true);
            }
        }
        eventosTick();
        if (ticks % SEG == 0) {
            actualizarInterfaz();
            for (ServerPlayerEntity p : conectados()) if (vivos.contains(p.getUuid())) Armas.efectosSet(p);
        }
        if (ticks >= 480 * SEG) terminarCTF(equipoLider());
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
        server.getPlayerManager().broadcast(Text.literal("§8[§6Arena§8] §f" + mensaje), false);
    }
}
