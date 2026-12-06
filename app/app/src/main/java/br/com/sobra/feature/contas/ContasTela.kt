package br.com.sobra.feature.contas

import androidx.compose.material3.AlertDialog
import br.com.sobra.core.ui.Segmentado
import br.com.sobra.core.ui.CampoTexto
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import br.com.sobra.AppContainer
import br.com.sobra.core.Competencia
import br.com.sobra.core.Money
import br.com.sobra.core.net.ContaMes
import br.com.sobra.core.net.GerarResposta
import br.com.sobra.core.ui.BotaoSecundario
import br.com.sobra.core.ui.CampoDinheiro
import br.com.sobra.core.ui.CargaView
import br.com.sobra.core.ui.Cartao
import br.com.sobra.core.ui.Chips
import br.com.sobra.core.ui.Etiqueta
import br.com.sobra.core.ui.Grupo
import br.com.sobra.core.ui.Icones
import br.com.sobra.core.ui.Linha
import br.com.sobra.core.ui.Rotulo
import br.com.sobra.core.ui.SeletorMes
import br.com.sobra.core.ui.Tela
import br.com.sobra.core.ui.Topo
import br.com.sobra.core.ui.Vazio
import br.com.sobra.core.ui.carregador
import br.com.sobra.core.ui.cores
import br.com.sobra.core.ui.rememberExecutor

private val FILTROS = listOf("Todas", "Fixas", "Dívidas", "Temporárias", "Parceladas")

private fun iconeDe(nome: String, tipo: String): ImageVector {
    val n = nome.lowercase()
    return when {
        "luz" in n || "energia" in n -> Icones.Raio
        "internet" in n || "wifi" in n -> Icones.Wifi
        "alug" in n || "condom" in n -> Icones.Casa
        "cart" in n || tipo == "divida" -> Icones.Cartao
        tipo == "temporaria" -> Icones.Presente
        else -> Icones.Calendario
    }
}

@Composable
fun ContasTela(c: AppContainer, mes: String, aoMudarMes: (String) -> Unit, recarga: Int, ir: (br.com.sobra.Destino) -> Unit = {}) {
    var parcelaSel by remember { mutableStateOf<br.com.sobra.core.net.ParcelaDoMes?>(null) }
    val dados = carregador(mes to recarga) { c.api.contas(mes) }
    val exec = rememberExecutor()
    var filtro by remember { mutableStateOf("Todas") }
    var editando by remember { mutableStateOf<ContaMes?>(null) }
    var pagandoDivida by remember { mutableStateOf<br.com.sobra.core.net.DividaDoMes?>(null) }
    var confirmarGerar by remember { mutableStateOf(false) }
    var resultado by remember { mutableStateOf<GerarResposta?>(null) }
    val proximo = Competencia.proximo(mes)
    val gastos = carregador(mes to recarga) { c.api.transacoes(mes) }
    var gastoSel by remember { mutableStateOf<br.com.sobra.core.net.Transacao?>(null) }

    Tela {
        Topo("Contas")
        SeletorMes(mes, aoMudarMes)
        Chips(FILTROS, filtro, { filtro = it })
        exec.aviso?.let { Text(it, color = cores.alert) }
        CargaView(dados.carga, aoTentarDeNovo = dados.recarregar) { r ->
            val contas = r.contas.filter {
                when (filtro) { "Fixas" -> it.tipo == "fixa"; "Dívidas" -> it.tipo == "divida"; "Temporárias" -> it.tipo == "temporaria"; "Parceladas" -> false; else -> true }
            }
            val parcelas = if (filtro == "Todas" || filtro == "Parceladas") r.parcelas else emptyList()
            // Compras no cartão de outro mês que vencem neste: a fatura entra no "A pagar".
            val cartao = if (filtro == "Todas") gastos.dados.orEmpty().filter { it.status == "confirmada" && it.data.take(7) < mes } else emptyList()
            val aPagar = contas.filter { it.status != "paga" }.sumOf { it.valor } + parcelas.filter { it.status != "paga" }.sumOf { it.valor } + cartao.sumOf { it.valor }
            val abertas = contas.count { it.status != "paga" } + parcelas.count { it.status != "paga" } + cartao.size
            if (r.dividas.isNotEmpty() && (filtro == "Todas" || filtro == "Dívidas")) {
                Rotulo("Dívidas que caem neste mês (saem do saldo de quem paga)")
                Grupo {
                    r.dividas.forEach { d ->
                        Linha(
                            titulo = d.pessoa,
                            subtitulo = listOfNotNull(d.descricao, d.origem?.let { "de ${Competencia.rotulo(it)}" }, if (d.dono == "ela") "paga: ela" else "paga: eu").joinToString(" · "),
                            icone = Icones.Pessoa, tag = if (d.saldo == 0L) "Pago" else null,
                            valor = Money.format(if (d.saldo == 0L) d.total else d.saldo),
                            aoTocar = { pagandoDivida = d },
                        )
                    }
                }
            }
            if (contas.isEmpty() && parcelas.isEmpty() && r.dividas.isEmpty()) {
                Vazio("Nenhuma conta", "Neste mês não há contas nesse filtro. Use o botão abaixo no mês anterior para gerar este.")
            } else {
                Cartao {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Rotulo("A pagar")
                            Text(Money.format(aPagar), color = cores.alert, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        }
                        Etiqueta("$abertas conta${if (abertas != 1) "s" else ""}", alerta = true)
                    }
                }
                Grupo {
                    contas.forEach { ct ->
                        Linha(
                            titulo = ct.nome,
                            subtitulo = "dia ${ct.diaVenc}",
                            dono = ct.dono,
                            icone = iconeDe(ct.nome, ct.tipo),
                            tag = when (ct.status) { "paga" -> "Pago"; "falta_valor" -> "Falta valor"; else -> null },
                            tagAlerta = ct.status == "falta_valor",
                            valor = Money.format(ct.valor) + if (ct.estimada) " (est.)" else "",
                            aoTocar = { editando = ct },
                        )
                    }
                    parcelas.forEach { p ->
                        Linha(
                            titulo = p.descricao, subtitulo = "Parcelada · ${p.rotulo}", icone = Icones.Carrinho, dono = p.dono,
                            tag = if (p.status == "paga") "Pago" else null, valor = Money.format(p.valor),
                            aoTocar = { parcelaSel = p },
                        )
                    }
                }
            }
        }
        val gastosDoMes = gastos.dados.orEmpty()
        if (filtro == "Todas" && gastosDoMes.isNotEmpty()) {
            Rotulo("Gastos lançados neste mês")
            Grupo {
                gastosDoMes.forEach { g ->
                    Linha(
                        titulo = g.estabelecimento, subtitulo = g.data.takeLast(5).split("-").reversed().joinToString("/"),
                        icone = Icones.Carrinho, dono = g.dono, tag = if (g.status != "confirmada") "A classificar" else if (g.data.take(7) < mes) "Cartão" else null,
                        valor = Money.format(g.valor), aoTocar = { gastoSel = g },
                    )
                }
            }
        }
        BotaoSecundario("Gerar ${Competencia.nomeDoMes(proximo).lowercase()}", { confirmarGerar = true })
    }

    gastoSel?.let { g ->
        AlertDialog(
            onDismissRequest = { gastoSel = null }, containerColor = cores.surface,
            title = { Text(g.estabelecimento, color = cores.ink) },
            text = { Text("${Money.format(g.valor)} · ${when (g.dono) { "eu" -> "meu"; "ela" -> "dela"; else -> "da casa" }}. Apagar este gasto? Não dá para desfazer pelo app.", color = cores.muted) },
            confirmButton = { TextButton(onClick = { gastoSel = null; exec.rodar(aoFim = { c.mudou() }) { c.api.apagarCompra(g.id) } }) { Text("Apagar", color = cores.alert) } },
            dismissButton = { TextButton(onClick = { gastoSel = null }) { Text("Cancelar") } },
        )
    }

    if (confirmarGerar) {
        AlertDialog(
            onDismissRequest = { confirmarGerar = false },
            containerColor = cores.surface,
            title = { Text("Gerar ${Competencia.rotuloLongo(proximo)}?", color = cores.ink) },
            text = { Text("Copia as contas fixas em aberto e traz as próximas parcelas. Contas variáveis ficam como \"falta valor\". Pode repetir sem duplicar.", color = cores.muted) },
            confirmButton = { TextButton(onClick = { confirmarGerar = false; exec.rodar { resultado = c.api.gerarProximoMes(mes); c.mudou() } }) { Text("Gerar") } },
            dismissButton = { TextButton(onClick = { confirmarGerar = false }) { Text("Cancelar") } },
        )
    }
    resultado?.let { r ->
        AlertDialog(
            onDismissRequest = { resultado = null },
            containerColor = cores.surface,
            title = { Text(if (r.jaExistia) "${Competencia.rotuloLongo(r.destino)} já estava pronto" else "${Competencia.rotuloLongo(r.destino)} gerado", color = cores.ink) },
            text = {
                Column {
                    Text("${r.contasCriadas.size} conta(s) criada(s) · ${r.parcelasCriadas} parcela(s) trazida(s)", color = cores.ink)
                    r.parcelasDoMes.forEach { p -> Text("${p.descricao} ${p.rotulo}${if (p.ultima) " (última!)" else ""} · ${Money.format(p.valor)}", color = cores.muted, fontSize = 13.sp) }
                }
            },
            confirmButton = { TextButton(onClick = { val d = r.destino; resultado = null; aoMudarMes(d) }) { Text("Ver o mês") } },
            dismissButton = { TextButton(onClick = { resultado = null }) { Text("Fechar") } },
        )
    }
    pagandoDivida?.let { d ->
        AlertDialog(
            onDismissRequest = { pagandoDivida = null },
            containerColor = cores.surface,
            title = { Text(if (d.saldo > 0) "Pagar ${d.pessoa}?" else "${d.pessoa} (paga)", color = cores.ink) },
            text = { Text(if (d.saldo > 0) "Registra o pagamento de ${Money.format(d.saldo)} e zera esta dívida." else "Foi marcada como paga. Se foi engano, reabra: nada é duplicado. Para mudar valor ou meses, use a aba Dívidas.", color = cores.ink) },
            confirmButton = {
                if (d.saldo > 0) TextButton(onClick = { pagandoDivida = null; exec.rodar(aoFim = { c.mudou() }) { c.api.pagarDivida(d.id, d.saldo, Competencia.hoje(), java.util.UUID.randomUUID().toString()) } }) { Text("Pagar") }
                else TextButton(onClick = { pagandoDivida = null; exec.rodar(aoFim = { c.mudou() }) { c.api.reabrirDivida(d.id) } }) { Text("Reabrir") }
            },
            dismissButton = { TextButton(onClick = { pagandoDivida = null }) { Text("Cancelar") } },
        )
    }
    parcelaSel?.let { p ->
        AlertDialog(
            onDismissRequest = { parcelaSel = null }, containerColor = cores.surface,
            title = { Text(p.descricao, color = cores.ink) },
            text = { Text("Parcela ${p.rotulo} · ${Money.format(p.valor)}. Para mudar o dono, ver o cronograma ou apagar o parcelado, abra \"Editar parcelado\".", color = cores.muted) },
            confirmButton = {
                TextButton(onClick = { parcelaSel = null; exec.rodar(aoFim = { c.mudou() }) { c.api.marcarParcela(p.planoId, p.numero, if (p.status == "paga") "aberta" else "paga") } }) {
                    Text(if (p.status == "paga") "Reabrir" else "Marcar paga")
                }
            },
            dismissButton = { TextButton(onClick = { parcelaSel = null; ir(br.com.sobra.Destino.ParceladoDetalhe(p.planoId)) }) { Text("Editar parcelado") } },
        )
    }
    editando?.let { ct ->
        var valor by remember(ct.id) { mutableStateOf(if (ct.valor > 0) Money.format(ct.valor).removePrefix("R$ ") else "") }
        var nome by remember(ct.id) { mutableStateOf(ct.nome) }
        var confirmaApagar by remember(ct.id) { mutableStateOf(false) }
        var donoConta by remember(ct.id) { mutableStateOf(ct.dono) }
        AlertDialog(
            onDismissRequest = { editando = null },
            containerColor = cores.surface,
            title = { Text("Editar conta", color = cores.ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CampoTexto(nome, { nome = it }, "Nome da conta")
                    CampoDinheiro(valor, { valor = it }, "Valor deste mês")
                    Rotulo("De quem é esta conta")
                    Segmentado(listOf("casa" to "Da casa", "eu" to "Minha", "ela" to "Dela"), donoConta, { donoConta = it })
                    if (donoConta != "casa") Rotulo("Conta pessoal: sai só do saldo de quem é, não do salário conjunto.")
                    if (confirmaApagar) {
                        Text("Apagar \"${ct.nome}\" de todos os meses? Não dá para desfazer pelo app.", color = cores.alert)
                        TextButton(onClick = { editando = null; exec.rodar(aoFim = { c.mudou() }) { c.api.apagarConta(ct.billId) } }) { Text("Sim, apagar a conta", color = cores.alert) }
                    } else {
                        TextButton(onClick = { confirmaApagar = true }) { Text("Apagar a conta (todos os meses)", color = cores.alert) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val v = Money.parse(valor)
                    val novoNome = nome.trim()
                    editando = null
                    exec.rodar(aoFim = { c.mudou() }) {
                        if ((novoNome.isNotEmpty() && novoNome != ct.nome) || donoConta != ct.dono) c.api.editarConta(ct.billId, novoNome.ifEmpty { ct.nome }, donoConta)
                        if (v != null) c.api.informarValor(ct.id, v)
                    }
                }) { Text("Salvar") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { editando = null; exec.rodar(aoFim = { c.mudou() }) { c.api.mudarStatus(ct.id, if (ct.status == "paga") "aberta" else "paga") } }) {
                        Text(if (ct.status == "paga") "Reabrir" else "Marcar paga")
                    }
                    TextButton(onClick = { editando = null; exec.rodar(aoFim = { c.mudou() }) { c.api.tirarDoMes(ct.id) } }) { Text("Tirar do mês", color = cores.alert) }
                }
            },
        )
    }
}
