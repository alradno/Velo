# Velo 0.4.3: corrección de iconos

27 de octubre de 2026. Cambio visual, versión 0.4.3, código 8.

- **Actualizar:** reconstruido con dos arcos circulares opuestos. Cada punta continúa su arco; desaparecen la segunda punta aislada y la curva irregular que hacían parecer el símbolo una letra.
- **Historial:** reconstruida la circunferencia y alineada la punta con la dirección del arco. Se aplica tanto a Actividad en la barra inferior como al selector Historial.
- **Estadísticas:** cerrados los contornos inferiores de las tres barras.
- **Calendario:** flechas anterior/siguiente sustituidas por vectores de la familia propia. Conservan las etiquetas de accesibilidad «Mes anterior» y «Mes siguiente».
- **Editor de horarios:** flecha vectorial entre las horas en lugar de un carácter de texto.
- **Perfiles:** marca vectorial del perfil activo, con descripción de accesibilidad.

Se revisaron los 29 vectores originales y el nuevo chevrón izquierdo a 17, 24 y 64 píxeles. Se mantienen el grosor de 1,7 unidades, las terminaciones y uniones redondas y la construcción única de los ImageVector. No se añadieron imágenes rasterizadas ni trabajo de dibujo por fotograma. Los demás iconos, el lanzador y los trazos de los controles no mostraron defectos equivalentes en la revisión.

Validación: compilación release reducida con R8 y lint sin errores; inspección en OPPO CPH2913/Android 17 de la barra de Actividad, barra inferior, perfil activo, editor de periodo y calendario. Las flechas del calendario avanzan de octubre a noviembre y vuelven a octubre; los borradores y el simulador se cierran sin guardar. La comprobación de refresco se realiza tanto en Historial como en Estadísticas. Los resultados detallados están en `validation/Velo-0.4.3-validacion.json`.

El APK conserva la firma de la entrega anterior y se instala como actualización. No se modifica el motor de filtrado ni el almacenamiento, no se generan llamadas y no se atribuyen nuevas pruebas de operador a este cambio visual.
