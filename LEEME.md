# Arena PvP Caos (Fabric 1.21.1)

Comandos: /arena generar [40-250] · unirse · lobby · salir · ranking · iniciar · terminar · borrar · evento [id]
Flujo: generar -> unirse (te lleva al lobby) -> iniciar -> pelea -> 30 s -> lobby -> generar (siguiente mapa).

## Novedades
- /arena islas [radio]  -> modo "islas PvP" (estilo SkyWars). También sale al azar (1 de cada 4 mapas).
- /arena auto on|off    -> genera, inicia (con 2+ jugadores en el lobby) y borra solo. Activo por defecto.
- Objetos propios con textura: instala arenapvp-recursos.zip como paquete de recursos (o en server.properties).
  Sin el pack los objetos funcionan igual, pero se ven como el objeto vanilla base.

## Última versión
- Lobby lejos de la arena (x=-600) para que no haga sombra; con pérgolas, estanques, podio, hologramas y parkour con cronómetro.
- /arena bandera [60-130]: captura la bandera por equipos de 2 (bandera 3D hecha de bloques). Primero a 3 capturas.
- Mapas automáticos de radio 150 (islas 75, bandera 100). /arena islas admite hasta 75.
- Más objetos propios y más probabilidad de aparición. Instala arenapvp-recursos.zip para ver sus texturas (32x32).
