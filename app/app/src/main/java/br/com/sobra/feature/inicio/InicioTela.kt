package br.com.sobra.feature.inicio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.sobra.Aba
import br.com.sobra.AppContainer
import br.com.sobra.Destino
import br.com.sobra.core.Competencia
import br.com.sobra.core.Money
import br.com.sobra.core.net.Dupla
import br.com.sobra.core.net.Pote
import br.com.sobra.core.ui.BotaoPrimario
import br.com.sobra.core.ui.CampoTexto
import br.com.sobra.core.ui.CargaView
import br.com.sobra.core.ui.LinhaValor
import br.com.sobra.core.ui.Cartao
import br.com.sobra.core.ui.Icones
import br.com.sobra.core.ui.Rotulo
import br.com.sobra.core.ui.Tela
import br.com.sobra.core.ui.carregador
import br.com.sobra.core.ui.cores
import br.com.sobra.core.ui.rememberExecutor

@Composable
fun InicioTela(c: AppContainer, mes: String, recarga: Int, ir: (Destino) -> Unit, aoMudarMes: (String) -> Unit = {}) {
    val pote = carregador(mes to recarga) { c.api.pote(mes) }
    val anterior = carregador(mes to recarga) { c.api.pote(br.com.sobra.core.Competencia.anterior(mes)) }
    val pessoas = carregador(recarga) { c.api.pessoas() }
    val compras = carregador(mes to recarga) { c.api.transacoes(mes) }
    val contas = carregador(mes to recarga) { c.api.contas(mes) }
    val vales = carregador(recarga) { c.api.vales() }
    val dividas = carregador(recarga) { c.api.dividas() }
    val metas = carregador(recarga) { c.api.metas() }
    val exec = rememberExecutor()

    val lista = pessoas.dados
    val faltaPessoas = lista != null && (lista.none { it.tipo == "eu" } || lista.none { it.tipo == "ela" })
    val inicial = lista?.firstOrNull { it.tipo == "eu" }?.nome?.firstOrNull()?.uppercase() ?: "S"
    val pendentes = compras.dados.orEmpty().filter { it.status == "a_classificar" }

    Tela {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Rotulo("O pote de vocês")
                Row(Modifier.heightIn44(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).clickable { aoMudarMes(Competencia.anterior(mes)) }, contentAlignment = Alignment.Center) {
                        Icon(Icones.Esquerda, contentDescription = "Mês anterior", tint = cores.muted, modifier = Modifier.size(20.dp))
                    }
                    Text(Competencia.nomeDoMes(mes), color = cores.ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Box(Modifier.size(36.dp).clickable { aoMudarMes(Competencia.proximo(mes)) }, contentAlignment = Alignment.Center) {
                        Icon(Icones.Direita, contentDescription = "Próximo mês", tint = cores.muted, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Box(Modifier.size(44.dp).clickable { ir(Destino.Notificacoes) }, contentAlignment = Alignment.Center) {
                Icon(Icones.Sino, contentDescription = "Notificações", tint = cores.ink, modifier = Modifier.size(22.dp))
                if (pendentes.isNotEmpty()) Box(Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 9.dp).size(10.dp).clip(CircleShape).background(cores.alert))
            }
            Box(Modifier.size(44.dp).clip(CircleShape).background(cores.soft), contentAlignment = Alignment.Center) {
                Text(inicial, color = cores.primary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (faltaPessoas) CadastroPessoas(exec.ocupado) { eu, ela ->
            exec.rodar(aoFim = { c.mudou() }) {
                val atuais = c.api.pessoas()
                if (atuais.none { it.tipo == "eu" }) c.api.criarPessoa(eu, "eu")
                if (atuais.none { it.tipo == "ela" }) c.api.criarPessoa(ela, "ela")
            }
        }
        exec.aviso?.let { Text(it, color = cores.alert) }

        CargaView(pote.carga, aoTentarDeNovo = pote.recarregar) { r ->
            if (r.pote.estado != "vazio") Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Box(
                    Modifier.size(32.dp).clip(CircleShape).background(cores.surface).border(1.dp, cores.line, CircleShape).clickable { ir(Destino.ComoChegou) },
                    contentAlignment = Alignment.Center,
                ) { Text("i", color = cores.primary, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
            }
            PoteBloco(r.pote, anterior.dados?.pote, br.com.sobra.core.Competencia.nomeDoMes(br.com.sobra.core.Competencia.anterior(mes)))
            // Mês sem salário: divide o Livre estimado ao meio e desconta o que é pessoal de cada um.
            val estimado = livreEstimado(r.pote, anterior.dados?.pote)
            val pExib = if (estimado != null) {
                val ela = Math.floorDiv(estimado, 2L)
                val eu = estimado - ela
                r.pote.copy(
                    livreReal = estimado, saldos = Dupla(eu, ela),
                    saldosPessoais = Dupla(eu - r.pote.contasPessoais.eu - r.pote.dividasDoMes.eu, ela - r.pote.contasPessoais.ela - r.pote.dividasDoMes.ela),
                )
            } else r.pote
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Saldo("Seu saldo", pExib.saldosPessoais.eu, Modifier.weight(1f), c, mes, pExib, "eu")
                Box(Modifier.width(18.dp).height(2.dp).background(cores.primary))
                Saldo("Saldo dela", pExib.saldosPessoais.ela, Modifier.weight(1f), c, mes, pExib, "ela")
            }
            if (pendentes.isNotEmpty()) {
                val soma = pendentes.sumOf { it.valor }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cores.warn)
                        .clickable { ir(Destino.RevisarCompras) }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("${pendentes.size} compra${if (pendentes.size > 1) "s" else ""} pra revisar", color = cores.warnInk, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text("Se estiverem certas, o Livre vai pra ${Money.formatInteiro(r.pote.livreReal - soma)}", color = cores.warnInk, fontSize = 13.sp)
                    }
                    Icon(Icones.Direita, contentDescription = null, tint = cores.warnInk, modifier = Modifier.size(18.dp))
                }
            }
        }

        val atalhos = buildList<Atalho> {
            contas.dados?.let { d ->
                // Compra no cartão feita em outro mês e que vence neste entra no "A pagar".
                val cartao = compras.dados.orEmpty().filter { it.status == "confirmada" && it.data.take(7) < mes }.sumOf { it.valor }
                val pendente = d.contas.filter { it.status != "paga" }.sumOf { it.valor } + d.parcelas.filter { it.status != "paga" }.sumOf { it.valor } + cartao
                val pago = d.contas.filter { it.status == "paga" }.sumOf { it.valor } + d.parcelas.filter { it.status == "paga" }.sumOf { it.valor }
                if (pendente > 0 || pago == 0L) add(Atalho("A pagar", Money.formatInteiro(pendente), cores.alert) { ir(Destino.IrParaAba(Aba.Contas)) })
                else add(Atalho("Pago", Money.formatInteiro(pago), cores.primary) { ir(Destino.IrParaAba(Aba.Contas)) })
            }
            vales.dados?.let { v -> add(Atalho("Vales", Money.formatInteiro(v.sumOf { it.saldo }), cores.secondary) { ir(Destino.Vales) }) }
            val doMes = contas.dados?.dividas.orEmpty()
            if (doMes.isNotEmpty()) {
                // dívidas que caem neste mês, somando as suas e as dela
                val faltaPagar = doMes.sumOf { it.saldo }
                if (faltaPagar > 0) add(Atalho("Dívidas", Money.formatInteiro(faltaPagar), cores.alert) { ir(Destino.IrParaAba(Aba.Dividas)) })
                else add(Atalho("Dívidas pagas", Money.formatInteiro(doMes.sumOf { it.total }), cores.primary) { ir(Destino.IrParaAba(Aba.Dividas)) })
            } else dividas.dados?.let { d -> add(Atalho("Dívidas", Money.formatInteiro(d.sumOf { it.saldo }), cores.muted) { ir(Destino.IrParaAba(Aba.Dividas)) }) }
            metas.dados.orEmpty().forEach { m ->
                val pct = if (m.alvo > 0) (m.guardado * 100 / m.alvo) else 0
                add(Atalho(m.nome, "$pct%", cores.secondary) { ir(Destino.Metas) })
            }
        }
        // 3 por linha, todos do mesmo tamanho; os que sobram ficam centralizados na linha de baixo
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val largura = (maxWidth - 12.dp) / 3
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                atalhos.chunked(3).forEach { linha ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                        linha.forEach { AtalhoChip(it, Modifier.width(largura)) }
                    }
                }
            }
        }
    }
}

private data class Atalho(val rotulo: String, val valor: String, val cor: androidx.compose.ui.graphics.Color, val aoTocar: () -> Unit)

private fun Modifier.heightIn44() = this.then(Modifier.height(44.dp))

@Composable
private fun PoteBloco(p: Pote, anterior: Pote? = null, mesAnterior: String = "") {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        when (p.estado) {
            "vazio" -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val base = anterior?.entradas ?: 0L
                val estimado = livreEstimado(p, anterior)
                if (base > 0 && estimado != null) {
                    val est = estimado
                    val sobraEst = (base - p.contas).coerceAtLeast(1L)
                    PoteVisual(if (est >= 0) "Livre estimado" else "Faltariam", kotlin.math.abs(est), "Base: $mesAnterior", "salário não lançado", (est.toFloat() / base.toFloat()).coerceIn(0f, 1f), est < 0)
                } else PoteVisual("Livre", 0L, "Mês novo", "lance o salário no botão +", 0.12f, false)
            }
            "no_vermelho" -> PoteVisual("Faltam", p.falta, "Gastos passaram da sobra", "de ${Money.formatInteiro(p.entradas)} de salários", 0.04f, true)
            else -> {
                val nivel = if (p.entradas > 0) (p.livreReal.toFloat() / p.entradas.toFloat()).coerceIn(0f, 1f) else 0f
                PoteVisual("Livre", p.livreReal, "${Money.formatInteiro(p.comprometido.total + p.gastosCasa)} comprometido", "de ${Money.formatInteiro(p.entradas)} de salários", nivel, false)
            }
        }
    }
}

/** Livre estimado de um mês sem salário: salários do mês anterior − contas da casa − comprometido. */
private fun livreEstimado(p: Pote, anterior: Pote?): Long? {
    val base = anterior?.entradas ?: 0L
    if (p.estado != "vazio" || base <= 0) return null
    return base - p.contas - p.comprometido.total - anterior!!.gastosCasa
}

@Composable
private fun Saldo(titulo: String, valor: Long, modifier: Modifier, c: AppContainer, mes: String, pote: Pote, quem: String) {
    var aberto by remember { mutableStateOf(false) }
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(cores.surface)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Rotulo(titulo)
            Text(Money.formatInteiro(valor), color = if (valor < 0) cores.alert else cores.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Box(
            Modifier.align(Alignment.TopEnd).padding(8.dp).size(26.dp).clip(CircleShape).border(1.dp, cores.line, CircleShape).clickable { aberto = true },
            contentAlignment = Alignment.Center,
        ) { Text("i", color = cores.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
    }
    if (aberto) {
        val contas = carregador(mes) { c.api.contas(mes) }
        val compras = carregador(mes) { c.api.transacoes(mes) }
        val parte = if (quem == "eu") pote.saldos.eu else pote.saldos.ela
        val dividasL = contas.dados?.dividas.orEmpty().filter { it.dono == quem }
        val contasL = contas.dados?.contas.orEmpty().filter { it.dono == quem }
        val parcelasL = contas.dados?.parcelas.orEmpty().filter { it.dono == quem }
        val gastosL = compras.dados.orEmpty().filter { it.dono == quem && it.status == "confirmada" && it.competencia == mes && it.data.take(7) == mes }
        val listado = dividasL.sumOf { it.total } + contasL.sumOf { it.valor } + parcelasL.sumOf { it.valor } + gastosL.sumOf { it.valor }
        val outros = parte - valor - listado
        AlertDialog(
            onDismissRequest = { aberto = false },
            containerColor = cores.surface,
            title = { Text(titulo, color = cores.ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Rotulo("Livre da casa ${Money.format(pote.livreReal)} ÷ 2")
                    LinhaValor("Sua metade do Livre", parte, negrito = true)
                    dividasL.forEach { d ->
                        LinhaValor("− ${d.pessoa}${d.descricao?.let { " ($it)" } ?: ""}", -d.total)
                    }
                    contasL.forEach { ct -> LinhaValor("− ${ct.nome}", -ct.valor) }
                    parcelasL.forEach { pc -> LinhaValor("− ${pc.descricao} (${pc.rotulo})", -pc.valor) }
                    gastosL.forEach { g -> LinhaValor("− ${g.estabelecimento}", -g.valor) }
                    if (outros != 0L) LinhaValor("− Metas e outros", -outros)
                    LinhaValor("Sobra para gastar", valor, negrito = true)
                    Rotulo("Dívidas e gastos pessoais saem só de quem deve; o Livre da casa não muda.")
                }
            },
            confirmButton = { TextButton(onClick = { aberto = false }) { Text("Ok") } },
        )
    }
}

@Composable
private fun AtalhoChip(a: Atalho, modifier: Modifier) {
    Column(
        modifier.height(58.dp).clip(RoundedCornerShape(20.dp)).background(cores.surface).border(1.dp, cores.line, RoundedCornerShape(20.dp))
            .clickable(onClick = a.aoTocar).padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text(a.rotulo, color = cores.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text(a.valor, color = a.cor, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun CadastroPessoas(ocupado: Boolean, aoSalvar: (String, String) -> Unit) {
    var eu by remember { mutableStateOf("") }
    var ela by remember { mutableStateOf("") }
    Cartao {
        Text("Primeiro acesso", color = cores.ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Rotulo("Quem divide o Pote? Digite os dois nomes.", Modifier.padding(bottom = 8.dp))
        CampoTexto(eu, { eu = it }, "Seu nome")
        CampoTexto(ela, { ela = it }, "Nome dela", Modifier.padding(top = 8.dp))
        BotaoPrimario("Salvar", { aoSalvar(eu.trim(), ela.trim()) }, Modifier.padding(top = 12.dp), habilitado = eu.isNotBlank() && ela.isNotBlank() && !ocupado)
    }
}
