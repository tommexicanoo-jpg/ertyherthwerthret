# Arena PvP Caos (Fabric 1.21.1)

Solo se instala en el SERVIDOR (o en quien abre el mundo en LAN), junto con Fabric API.
Los demás pueden entrar con Minecraft 1.21.1 normal.

## Compilar (Java 21)
Windows:  gradlew.bat build
Linux/Mac: chmod +x gradlew && ./gradlew build
El mod queda en build/libs/arenapvp-1.0.0.jar (copiarlo a la carpeta mods).
Sin PC para compilar: sube la carpeta a un repositorio de GitHub y descarga el jar en la pestaña Actions.

## Comandos
/arena generar [radio 40-100]   crea la arena (op)
/arena unirse | salir           apuntarse (si nadie se apunta, juegan todos)
/arena iniciar                  empieza (op)
/arena evento [id]              fuerza un evento (op)
/arena terminar                 corta la pelea (op)
/arena borrar                   borra la arena (op)

## Ritmo de una partida
10 s de cuenta, 12 s de inmunidad, tormenta desde 0:30, muerte súbita en 4:00, límite 5:00.
30 s después del final se restauran los jugadores y se borra la arena.

## Notas
- La arena vive en su propia dimensión vacía: no toca tu mundo.
- Tu inventario y posición se guardan antes de pelear y se devuelven al acabar.
- El servidor necesita pvp=true en server.properties.
