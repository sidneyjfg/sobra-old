package br.com.sobra.feature.dividas

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.sobra.AppContainer
import br.com.sobra.Destino
import br.com.sobra.core.Competencia
import br.com.sobra.core.Money
import br.com.sobra.core.net.Divida
import br.com.sobra.core.ui.BotaoPrimario
import br.com.sobra.core.ui.CampoDinheiro
import br.com.sobra.core.ui.CampoTexto
import br.com.sobra.core.ui.CargaView
import br.com.sobra.core.ui.Cartao
import br.com.sobra.core.ui.Chips
import br.com.sobra.core.ui.Grupo
import br.com.sobra.core.ui.Icones
import br.com.sobra.core.ui.Linha
import br.com.sobra.core.ui.Rotulo
import br.com.sobra.core.ui.SeletorMes
import br.com.sobra.core.ui.Segmentado
import br.com.sobra.core.ui.Tela
import br.com.sobra.core.ui.Topo
import br.com.sobra.core.ui.Vazio
import br.com.sobra.core.ui.carregador
import br.com.sobra.core.ui.cores
import br.com.sobra.core.ui.rememberExecutor
import java.util.UUID

@Composable
fun DividasTela(c: AppContainer, mes: String, aoMudarMes: (String) -> Unit, recarga: Int, ir: (Destino) -> Unit) {
    var verTodas by remember { mutableStateOf(false) }
    var editandoDivida by remember { mutableStateOf<br.com.sobra.core.net.Divida?>(null) }
    val dados = carregador(recarga) { c.api.dividas() }
    val exec = rememberExecutor()
    var pagando by remember { mutableStateOf<Divida?>(null) }

    Tela {
        Topo("Dívidas") {
            Box(Modifier.size(44.dp).clickable { ir(Destino.NovaDivida) }, contentAlignment = Alignment.Center) {
                Icon(Icones.Mais, contentDescription = "Nova dívida", tint = cores.primary)
            }
        }
        if (!verTodas) SeletorMes(mes, aoMudarMes)
        Segmentado(listOf("mes" to "Do mês", "todas" to "Todas"), if (verTodas) "todas" else "mes", { verTodas = it == "todas" })
        exec.aviso?.let { Text(it, color = cores.alert) }
        CargaView(dados.carga, aoTentarDeNovo = dados.recarregar) { todas ->
            // "Do mês": dívidas que caem neste mês (ou, sem mês de queda, as do mês de origem).
            val lista = if (verTodas) todas else todas.filter { (it.vence ?: it.origem) == mes }
            val abertas = lista.filter { it.saldo > 0 }
            val pagas = lista.filter { it.saldo == 0L }
            if (lista.isEmpty()) {
                Vazio(if (verTodas) "Sem dívidas" else "Nada neste mês", if (verTodas) "Quando você dever alguém (pai, mãe...), cadastre aqui com o botão +." else "Nenhuma dívida cai neste mês. Toque em \"Todas\" para ver todas.")
            } else {
                Cartao {
                    Rotulo("Você deve")
                    Text(Money.formatInteiro(abertas.sumOf { it.saldo }), color = cores.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
                fun sub(d: Divida) = listOfNotNull(d.descricao, d.parcelas?.let { "$it parcelas" }, d.origem?.let { "de ${Competencia.rotulo(it)}" }, d.vence?.let { "cai em ${Competencia.rotulo(it)}" }, if (d.dono == "ela") "dela" else null).joinToString(" · ").ifBlank { null }
                if (abertas.isNotEmpty()) Grupo {
                    abertas.forEach { d ->
                        Linha(titulo = d.pessoa, subtitulo = sub(d), icone = Icones.Pessoa, tag = if (d.forma == "cartao") "Cartão" else "Pix", valor = Money.format(d.saldo), aoTocar = { pagando = d })
                    }
                }
                if (pagas.isNotEmpty()) {
                    Rotulo("Pagas (toque para reabrir, editar ou apagar)")
                    Grupo {
                        pagas.forEach { d ->
                            Linha(titulo = d.pessoa, subtitulo = sub(d), icone = Icones.Pessoa, tag = "Pago", valor = Money.format(d.total), aoTocar = { pagando = d })
                        }
                    }
                }
            }
        }
    }
    pagando?.let { d ->
        var valor by remember(d.id) { mutableStateOf("") }
        var confirmaApagar by remember(d.id) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { pagando = null },
            containerColor = cores.surface,
            title = { Text(d.pessoa, color = cores.ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (d.saldo > 0) CampoDinheiro(valor, { valor = it }, "Valor pago (deve ${Money.format(d.saldo)})")
                    else Text("Dívida paga: ${Money.format(d.total)}.", color = cores.ink)
                    TextButton(onClick = { editandoDivida = d; pagando = null }) { Text("Editar valor, descrição e meses") }
                    if (d.saldo < d.total) TextButton(onClick = { pagando = null; exec.rodar(aoFim = { c.mudou() }) { c.api.reabrirDivida(d.id) } }) { Text("Reabrir (desfazer os pagamentos)") }
                    if (confirmaApagar) {
                        Text("Apagar esta dívida de vez?", color = cores.alert)
                        TextButton(onClick = { pagando = null; exec.rodar(aoFim = { c.mudou() }) { c.api.apagarDivida(d.id) } }) { Text("Sim, apagar", color = cores.alert) }
                    } else TextButton(onClick = { confirmaApagar = true }) { Text("Apagar dívida", color = cores.alert) }
                }
            },
            confirmButton = {
                if (d.saldo > 0) TextButton(onClick = {
                    val v = Money.parse(valor)
                    pagando = null
                    if (v != null && v > 0) exec.rodar(aoFim = { c.mudou() }) { c.api.pagarDivida(d.id, v, Competencia.hoje(), UUID.randomUUID().toString()) }
                }) { Text("Registrar pagamento") } else TextButton(onClick = { pagando = null }) { Text("Fechar") }
            },
            dismissButton = if (d.saldo > 0) ({ TextButton(onClick = { pagando = null }) { Text("Cancelar") } }) else null,
        )
    }
    editandoDivida?.let { d ->
        var dono by remember(d.id) { mutableStateOf(d.dono) }
        var origem by remember(d.id) { mutableStateOf(d.origem ?: Competencia.anterior(Competencia.atual())) }
        var cai by remember(d.id) { mutableStateOf(d.vence != null) }
        var vence by remember(d.id) { mutableStateOf(d.vence ?: Competencia.atual()) }
        var total by remember(d.id) { mutableStateOf(Money.format(d.total).removePrefix("R$ ")) }
        var desc by remember(d.id) { mutableStateOf(d.descricao.orEmpty()) }
        var forma by remember(d.id) { mutableStateOf(d.forma) }
        AlertDialog(
            onDismissRequest = { editandoDivida = null },
            containerColor = cores.surface,
            title = { Text("Editar ${d.pessoa}", color = cores.ink) },
            text = {
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CampoDinheiro(total, { total = it }, "Valor total")
                    CampoTexto(desc, { desc = it }, "Descrição")
                    Segmentado(listOf("cartao" to "Cartão", "pix" to "Pix"), forma, { forma = it })
                    Rotulo("Quem paga")
                    Segmentado(listOf("eu" to "Eu", "ela" to "Ela"), dono, { dono = it })
                    Rotulo("De qual mês é")
                    SeletorMes(origem, { origem = it })
                    Rotulo("Cai em qual mês?")
                    Segmentado(listOf("sim" to "Cai num mês", "nao" to "Sem mês"), if (cai) "sim" else "nao", { cai = it == "sim" })
                    if (cai) SeletorMes(vence, { vence = it })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val t = Money.parse(total)
                    editandoDivida = null
                    if (t != null && t > 0) exec.rodar(aoFim = { c.mudou() }) { c.api.ajustarDivida(d.id, dono, origem, if (cai) vence else null, t, desc.trim().ifBlank { null }, forma) }
                }) { Text("Salvar") }
            },
            dismissButton = { TextButton(onClick = { editandoDivida = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
fun NovaDividaTela(c: AppContainer, aoVoltar: () -> Unit) {
    val pessoas = carregador(Unit) { c.api.pessoas().filter { it.tipo == "terceiro" } }
    val exec = rememberExecutor()
    var nome by remember { mutableStateOf("") }
    var forma by remember { mutableStateOf("cartao") }
    var total by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var parcelas by remember { mutableStateOf("") }
    var dono by remember { mutableStateOf("eu") }
    var cai by remember { mutableStateOf(true) }
    var origem by remember { mutableStateOf(Competencia.anterior(Competencia.atual())) }
    var vence by remember { mutableStateOf(Competencia.atual()) }
    var mensal by remember { mutableStateOf(false) }
    var atual by remember { mutableStateOf("1") }
    val v = Money.parse(total)
    val nTotal = parcelas.toIntOrNull() ?: 0
    val nAtual = atual.toIntOrNull() ?: 0
    val parcelasOk = !mensal || (nTotal >= 2 && nAtual in 1..nTotal)

    Tela {
        Topo("Nova dívida", aoVoltar)
        Rotulo("A quem você deve")
        pessoas.dados?.let { ps -> if (ps.isNotEmpty()) Chips(ps.map { it.nome }, nome, { nome = it }) }
        CampoTexto(nome, { nome = it }, "Nome (ex.: Pai)")
        Rotulo("Forma")
        Segmentado(listOf("cartao" to "Cartão", "pix" to "Pix"), forma, { forma = it })
        Rotulo("Como é a dívida")
        Segmentado(listOf("unica" to "Um valor só", "mensal" to "Parcelas por mês"), if (mensal) "mensal" else "unica", { mensal = it == "mensal"; if (mensal) cai = true })
        CampoDinheiro(total, { total = it }, if (mensal) "Valor de cada parcela" else "Valor total")
        CampoTexto(desc, { desc = it }, "Descrição (opcional)")
        CampoTexto(parcelas, { parcelas = it.filter { ch -> ch.isDigit() } }, if (mensal) "Total de parcelas" else "Parcelas (opcional)", numero = true)
        if (mensal) {
            CampoTexto(atual, { atual = it.filter { ch -> ch.isDigit() } }, "Parcela do mês abaixo (ex.: 5)", numero = true)
            Rotulo("Cada parcela, da atual até a última, vira uma dívida em um mês seguinte e sai do saldo de quem paga.")
        }
        Rotulo("Quem paga")
        Segmentado(listOf("eu" to "Eu", "ela" to "Ela"), dono, { dono = it })
        Rotulo("De qual mês é a dívida")
        SeletorMes(origem, { origem = it })
        Rotulo(if (mensal) "Mês da parcela atual" else "Cai em qual mês? (sai do saldo de quem paga naquele mês)")
        if (!mensal) Segmentado(listOf("sim" to "Cai num mês", "nao" to "Sem mês"), if (cai) "sim" else "nao", { cai = it == "sim" })
        if (cai) SeletorMes(vence, { vence = it })
        exec.aviso?.let { Text(it, color = cores.alert) }
        BotaoPrimario("Salvar", {
            exec.rodar(aoFim = { c.mudou(); aoVoltar() }) {
                val existente = c.api.pessoas().firstOrNull { it.tipo == "terceiro" && it.nome.equals(nome.trim(), ignoreCase = true) }
                if (existente == null) c.api.criarPessoa(nome.trim(), "terceiro")
                val id = (existente ?: c.api.pessoas().first { it.tipo == "terceiro" && it.nome.equals(nome.trim(), ignoreCase = true) }).id
                if (mensal) {
                    // Uma dívida por mês, da parcela atual até a última; cada uma cai no seu mês.
                    var mes = vence
                    for (k in nAtual..nTotal) {
                        val rotulo = "$k/$nTotal"
                        c.api.criarDivida(id, forma, v!!, listOfNotNull(desc.trim().ifBlank { null }, rotulo).joinToString(" · "), nTotal, dono, origem, mes)
                        mes = Competencia.proximo(mes)
                    }
                } else {
                    c.api.criarDivida(id, forma, v!!, desc.trim().ifBlank { null }, parcelas.toIntOrNull(), dono, origem, if (cai) vence else null)
                }
            }
        }, habilitado = nome.isNotBlank() && v != null && v > 0 && parcelasOk && !exec.ocupado)
    }
}
