package com.garza.tablero

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// ============================================================
// Garza Tablero TV: pedidos del dia en pantalla grande.
// Lee de Supabase (tablas pedido / pedido_linea) cada 15 s con
// la llave publicable guardada SOLO en esta TV (nunca en el
// codigo ni en el repo). Sin interaccion: el control remoto
// solo se usa para la configuracion inicial.
// ============================================================

private val Fondo = Color(0xFF14101F)
private val Superficie = Color(0xFF241D38)
private val SuperficieLista = Color(0xFF17351F)
private val Dorado = Color(0xFFF5C542)
private val Verde = Color(0xFF4ADE80)
private val Rojo = Color(0xFFFF5252)
private val TextoSuave = Color(0xFFCFC8E6)

private const val URL_DEFECTO = "https://hihjodefjekrvbwgamkc.supabase.co"

data class LineaPedido(
    val nombre: String,
    val cantidad: Double,
    val unidad: String
)

data class PedidoTV(
    val uuid: String,
    val cliente: String,
    val horaRecogida: String,
    val estado: String,
    val nota: String,
    val lineas: List<LineaPedido>
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // La tele nunca se duerme mientras el tablero esta abierto.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize(), color = Fondo) {
                    TableroApp()
                }
            }
        }
    }
}

@Composable
private fun TableroApp() {
    val contexto = LocalContext.current
    val prefs = remember {
        contexto.getSharedPreferences("tablero", Context.MODE_PRIVATE)
    }
    var url by remember {
        mutableStateOf(prefs.getString("url", URL_DEFECTO) ?: URL_DEFECTO)
    }
    var llave by remember { mutableStateOf(prefs.getString("llave", "") ?: "") }
    var configurando by remember { mutableStateOf(llave.isBlank()) }

    if (configurando) {
        PantallaConfiguracion(
            urlInicial = url,
            llaveInicial = llave,
            onGuardar = { nuevaUrl, nuevaLlave ->
                url = nuevaUrl.trim().trimEnd('/')
                llave = nuevaLlave.trim()
                prefs.edit().putString("url", url).putString("llave", llave).apply()
                configurando = false
            },
            onCancelar = if (llave.isNotBlank()) {
                { configurando = false }
            } else null
        )
    } else {
        PantallaTablero(
            url = url,
            llave = llave,
            onConfigurar = { configurando = true }
        )
    }
}

@Composable
private fun PantallaConfiguracion(
    urlInicial: String,
    llaveInicial: String,
    onGuardar: (String, String) -> Unit,
    onCancelar: (() -> Unit)?
) {
    var url by remember { mutableStateOf(urlInicial) }
    var llave by remember { mutableStateOf(llaveInicial) }
    Column(
        modifier = Modifier.fillMaxSize().padding(64.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("GARZA · Tablero de pedidos", fontSize = 44.sp,
            fontWeight = FontWeight.Bold, color = Dorado)
        Spacer(Modifier.height(16.dp))
        Text(
            "Pega la llave publicable de Supabase (la misma de las tablets). " +
                "Queda guardada solo en esta televisión, nunca en el código. " +
                "La llave secreta jamás va aquí.",
            fontSize = 24.sp, color = TextoSuave
        )
        Spacer(Modifier.height(32.dp))
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("Dirección de Supabase", fontSize = 20.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(20.dp))
        OutlinedTextField(
            value = llave,
            onValueChange = { llave = it },
            label = { Text("Llave publicable (publishable key)", fontSize = 20.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(32.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Button(
                onClick = { onGuardar(url, llave) },
                enabled = url.isNotBlank() && llave.isNotBlank()
            ) {
                Text("Guardar y mostrar pedidos", fontSize = 26.sp)
            }
            if (onCancelar != null) {
                TextButton(onClick = onCancelar) {
                    Text("Cancelar", fontSize = 26.sp)
                }
            }
        }
    }
}

@Composable
private fun PantallaTablero(
    url: String,
    llave: String,
    onConfigurar: () -> Unit
) {
    var pedidos by remember { mutableStateOf<List<PedidoTV>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var cargadoUnaVez by remember { mutableStateOf(false) }
    var ahora by remember { mutableStateOf(LocalDateTime.now()) }
    val uuidsConocidos = remember { mutableSetOf<String>() }
    var primeraCarga by remember { mutableStateOf(true) }

    // Reloj cada segundo.
    LaunchedEffect(Unit) {
        while (true) {
            ahora = LocalDateTime.now()
            delay(1000)
        }
    }

    // Pedidos cada 15 segundos.
    LaunchedEffect(url, llave) {
        while (true) {
            val resultado = withContext(Dispatchers.IO) {
                runCatching { bajarPedidos(url, llave) }
            }
            resultado.onSuccess { lista ->
                val nuevos = lista.map { it.uuid }
                    .filter { it !in uuidsConocidos }
                if (!primeraCarga && nuevos.isNotEmpty()) {
                    sonarCampanita()
                }
                uuidsConocidos.clear()
                uuidsConocidos.addAll(lista.map { it.uuid })
                primeraCarga = false
                pedidos = lista
                error = null
                cargadoUnaVez = true
            }.onFailure {
                error = "Sin conexión con Supabase. Revisa el internet " +
                    "de la televisión; sigo reintentando solo."
                cargadoUnaVez = true
            }
            delay(15_000)
        }
    }

    val pendientes = pedidos.filter { it.estado == "PENDIENTE" }
    val listos = pedidos.filter { it.estado == "LISTO" }

    Column(modifier = Modifier.fillMaxSize().padding(28.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("GARZA", fontSize = 52.sp, fontWeight = FontWeight.Bold,
                    color = Dorado)
                Text("Molino y Tortillería · Pedidos de hoy",
                    fontSize = 24.sp, color = TextoSuave)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    ahora.format(DateTimeFormatter.ofPattern("h:mm a", Locale("es", "MX"))),
                    fontSize = 52.sp, fontWeight = FontWeight.Bold, color = Color.White
                )
                Text(
                    ahora.format(
                        DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale("es", "MX"))
                    ).replaceFirstChar { it.uppercase() },
                    fontSize = 22.sp, color = TextoSuave
                )
            }
            Spacer(Modifier.width(24.dp))
            TextButton(onClick = onConfigurar) {
                Text("⚙ Configurar", fontSize = 20.sp, color = TextoSuave)
            }
        }

        if (error != null) {
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier.fillMaxWidth()
                    .background(Color(0xFF4A1620), RoundedCornerShape(14.dp))
                    .padding(16.dp)
            ) {
                Text("⚠ $error", fontSize = 24.sp, color = Color(0xFFFFCDD2))
            }
        }

        Spacer(Modifier.height(20.dp))

        if (!cargadoUnaVez) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Cargando pedidos…", fontSize = 36.sp, color = TextoSuave)
            }
        } else {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                ColumnaPedidos(
                    titulo = "⏳ Pendientes",
                    cantidad = pendientes.size,
                    colorTitulo = Dorado,
                    pedidos = pendientes,
                    ahora = ahora,
                    vacio = "No hay pedidos pendientes 🎉",
                    modifier = Modifier.weight(1.4f).fillMaxHeight()
                )
                ColumnaPedidos(
                    titulo = "✅ Listos para recoger",
                    cantidad = listos.size,
                    colorTitulo = Verde,
                    pedidos = listos,
                    ahora = ahora,
                    vacio = "Nada listo todavía",
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun ColumnaPedidos(
    titulo: String,
    cantidad: Int,
    colorTitulo: Color,
    pedidos: List<PedidoTV>,
    ahora: LocalDateTime,
    vacio: String,
    modifier: Modifier = Modifier
) {
    // La tele esta inerte: nadie hace scroll. Los pedidos se reparten
    // en paginas que caben completas (ninguna tarjeta se corta) y la
    // pagina rota sola cada 8 segundos.
    BoxWithConstraints(modifier = modifier) {
        val altoTitulo = 52.dp
        val altoIndicador = 34.dp
        val altoDisponible = maxHeight - altoTitulo - altoIndicador
        val paginas = remember(pedidos, maxHeight, maxWidth) {
            paginarPedidos(pedidos, altoDisponible, maxWidth)
        }
        var pagina by remember { mutableStateOf(0) }
        LaunchedEffect(paginas.size) {
            if (paginas.size > 1) {
                while (true) {
                    delay(8_000)
                    pagina = (pagina + 1) % paginas.size
                }
            }
        }
        val paginaActual = if (paginas.isEmpty()) 0 else pagina % paginas.size

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(altoTitulo),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    titulo, fontSize = 34.sp, fontWeight = FontWeight.Bold,
                    color = colorTitulo, maxLines = 1, softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(10.dp))
                // Contador en su propia pastilla: nunca se baja de linea.
                Box(
                    modifier = Modifier
                        .background(Superficie, RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp, vertical = 2.dp)
                ) {
                    Text(
                        "($cantidad)", fontSize = 30.sp,
                        fontWeight = FontWeight.Bold, color = colorTitulo,
                        maxLines = 1, softWrap = false
                    )
                }
            }
            if (pedidos.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f)
                        .background(Superficie, RoundedCornerShape(18.dp))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(vacio, fontSize = 28.sp, color = TextoSuave)
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    paginas[paginaActual].forEach { pedido ->
                        TarjetaPedido(pedido, ahora)
                    }
                }
            }
            Box(
                modifier = Modifier.fillMaxWidth().height(altoIndicador),
                contentAlignment = Alignment.Center
            ) {
                if (paginas.size > 1) {
                    val puntos = (0 until paginas.size).joinToString(" ") {
                        if (it == paginaActual) "●" else "○"
                    }
                    Text(
                        "Página ${paginaActual + 1} de ${paginas.size}   $puntos",
                        fontSize = 22.sp, color = TextoSuave,
                        maxLines = 1, softWrap = false
                    )
                }
            }
        }
    }
}

// Reparte los pedidos en paginas segun el alto real disponible,
// estimando el alto de cada tarjeta (lineas de producto y nota,
// contando los renglones que envuelven segun el ancho). Asi ninguna
// tarjeta queda cortada a la mitad de la pantalla.
private fun paginarPedidos(
    pedidos: List<PedidoTV>,
    altoDisponible: Dp,
    anchoColumna: Dp
): List<List<PedidoTV>> {
    if (pedidos.isEmpty()) return emptyList()
    val separacion = 14.dp
    val paginas = mutableListOf<MutableList<PedidoTV>>()
    var paginaActual = mutableListOf<PedidoTV>()
    var altoUsado = 0.dp
    for (pedido in pedidos) {
        val alto = altoEstimadoTarjeta(pedido, anchoColumna)
        val extra = if (paginaActual.isEmpty()) alto else separacion + alto
        if (paginaActual.isNotEmpty() && altoUsado + extra > altoDisponible) {
            paginas.add(paginaActual)
            paginaActual = mutableListOf(pedido)
            altoUsado = alto
        } else {
            paginaActual.add(pedido)
            altoUsado += extra
        }
    }
    if (paginaActual.isNotEmpty()) paginas.add(paginaActual)
    return paginas
}

private fun altoEstimadoTarjeta(pedido: PedidoTV, anchoColumna: Dp): Dp {
    // Caracteres aproximados por renglon a 28sp en esta columna.
    val caracteresPorRenglon = (anchoColumna.value / 15f).toInt().coerceAtLeast(18)
    fun renglones(texto: String): Int =
        ((texto.length + caracteresPorRenglon - 1) / caracteresPorRenglon)
            .coerceAtLeast(1)
    var alto = 40.dp // relleno vertical de la tarjeta
    alto += 46.dp // cliente + hora (36sp)
    alto += 34.dp // espera / listo (26sp)
    alto += 8.dp
    for (linea in pedido.lineas) {
        val texto = "• ${cantidadTexto(linea.cantidad)} " +
            "${unidadTexto(linea.unidad, linea.cantidad)} — ${linea.nombre}"
        alto += (36 * renglones(texto)).dp
    }
    if (pedido.nota.isNotBlank()) {
        alto += 6.dp + (32 * renglones("📝 ${pedido.nota}")).dp
    }
    return alto + 10.dp // margen de seguridad para que nunca se corte
}

@Composable
private fun TarjetaPedido(pedido: PedidoTV, ahora: LocalDateTime) {
    val esListo = pedido.estado == "LISTO"
    val minutos = minutosParaRecogida(pedido.horaRecogida, ahora.toLocalTime())
    val vencido = !esListo && minutos != null && minutos < 0
    val fondo = if (esListo) SuperficieLista else Superficie
    val borde = when {
        vencido -> Rojo
        esListo -> Verde
        else -> Color.Transparent
    }
    Column(
        modifier = Modifier.fillMaxWidth()
            .background(fondo, RoundedCornerShape(18.dp))
            .border(3.dp, borde, RoundedCornerShape(18.dp))
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                pedido.cliente.ifBlank { "Cliente" },
                fontSize = 36.sp, fontWeight = FontWeight.Bold,
                color = Color.White, maxLines = 1, softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                pedido.horaRecogida.ifBlank { "--:--" },
                fontSize = 36.sp, fontWeight = FontWeight.Bold,
                color = if (vencido) Rojo else Dorado
            )
        }
        val espera = when {
            esListo -> "¡Listo! Recoger en mostrador"
            minutos == null -> ""
            minutos < 0 -> "¡Ya es hora! (${-minutos} min de retraso)"
            minutos == 0 -> "¡Ya es hora!"
            minutos == 1 -> "Falta 1 minuto"
            else -> "Faltan $minutos minutos"
        }
        if (espera.isNotEmpty()) {
            Text(
                espera, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                color = when {
                    vencido || minutos == 0 -> Rojo
                    esListo -> Verde
                    else -> TextoSuave
                }
            )
        }
        Spacer(Modifier.height(8.dp))
        pedido.lineas.forEach { linea ->
            Text(
                "• ${cantidadTexto(linea.cantidad)} " +
                    "${unidadTexto(linea.unidad, linea.cantidad)}" +
                    " — ${linea.nombre}",
                fontSize = 28.sp, color = Color.White
            )
        }
        if (pedido.nota.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text("📝 ${pedido.nota}", fontSize = 24.sp, color = Dorado)
        }
    }
}

private fun minutosParaRecogida(hora: String, ahora: LocalTime): Int? {
    val partes = hora.trim().split(":")
    if (partes.size < 2) return null
    val h = partes[0].toIntOrNull() ?: return null
    val m = partes[1].take(2).toIntOrNull() ?: return null
    if (h !in 0..23 || m !in 0..59) return null
    return (h * 60 + m) - (ahora.hour * 60 + ahora.minute)
}

private fun cantidadTexto(cantidad: Double): String {
    return if (cantidad % 1.0 == 0.0) cantidad.toLong().toString()
    else String.format(Locale.US, "%.3f", cantidad).trimEnd('0').trimEnd('.')
}

private fun unidadTexto(unidad: String, cantidad: Double = 0.0): String =
    when (unidad.trim().uppercase(Locale.ROOT)) {
        "KG", "KILO", "KILOS", "" -> "kg"
        "PIEZA", "PIEZAS", "PZA", "PZAS" -> "pza"
        "LITRO", "LITROS", "L", "LT", "LTS" ->
            if (cantidad == 1.0) "litro" else "litros"
        else -> unidad.trim().lowercase(Locale.ROOT)
    }

private fun sonarCampanita() {
    runCatching {
        val tono = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
        tono.startTone(ToneGenerator.TONE_PROP_BEEP, 450)
        // Se libera solo al terminar el tono; no bloquear la UI.
        Thread {
            Thread.sleep(600)
            tono.release()
        }.start()
    }
}

// ---------- Supabase REST (sin librerias pesadas) ----------

private fun bajarPedidos(urlBase: String, llave: String): List<PedidoTV> {
    val hoy = LocalDate.now().toString()
    val pedidosJson = getJson(
        "$urlBase/rest/v1/pedido?select=uuid,cliente,hora_recogida,estado,nota" +
            "&fecha_recogida=eq.$hoy" +
            "&estado=in.(PENDIENTE,LISTO)" +
            "&order=hora_recogida.asc",
        llave
    )
    val pedidos = mutableListOf<PedidoTV>()
    val uuids = mutableListOf<String>()
    for (i in 0 until pedidosJson.length()) {
        val o = pedidosJson.getJSONObject(i)
        val uuid = o.optString("uuid")
        uuids.add(uuid)
        pedidos.add(
            PedidoTV(
                uuid = uuid,
                cliente = o.optString("cliente"),
                horaRecogida = o.optString("hora_recogida"),
                estado = o.optString("estado", "PENDIENTE"),
                nota = o.optString("nota"),
                lineas = emptyList()
            )
        )
    }
    if (uuids.isEmpty()) return pedidos

    val lista = uuids.joinToString(",")
    val lineasJson = getJson(
        "$urlBase/rest/v1/pedido_linea" +
            "?select=pedido_uuid,nombre_producto,cantidad,unidad" +
            "&pedido_uuid=in.($lista)",
        llave
    )
    val lineasPorPedido = mutableMapOf<String, MutableList<LineaPedido>>()
    for (i in 0 until lineasJson.length()) {
        val o = lineasJson.getJSONObject(i)
        val pedidoUuid = o.optString("pedido_uuid")
        lineasPorPedido.getOrPut(pedidoUuid) { mutableListOf() }.add(
            LineaPedido(
                nombre = o.optString("nombre_producto"),
                cantidad = o.optDouble("cantidad", 0.0),
                unidad = o.optString("unidad", "KG")
            )
        )
    }
    return pedidos.map { it.copy(lineas = lineasPorPedido[it.uuid] ?: emptyList()) }
}

private fun getJson(urlTexto: String, llave: String): JSONArray {
    val conexion = URL(urlTexto).openConnection() as HttpURLConnection
    conexion.requestMethod = "GET"
    conexion.connectTimeout = 10_000
    conexion.readTimeout = 10_000
    conexion.setRequestProperty("apikey", llave)
    conexion.setRequestProperty("Authorization", "Bearer $llave")
    conexion.setRequestProperty("Accept", "application/json")
    try {
        val codigo = conexion.responseCode
        val flujo = if (codigo in 200..299) conexion.inputStream
        else conexion.errorStream
        val texto = flujo?.bufferedReader()?.readText() ?: ""
        if (codigo !in 200..299) {
            throw IllegalStateException("Supabase respondio $codigo")
        }
        return JSONArray(texto)
    } finally {
        conexion.disconnect()
    }
}
