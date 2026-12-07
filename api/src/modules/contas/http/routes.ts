import type { FastifyPluginAsync } from 'fastify';
import { z } from 'zod';
import { n, type Db } from '../../../shared/db';
import { centavosOuZero, competencia, data, dono, idParams, mesParams } from '../../../shared/schemas';
import { naoEncontrado } from '../../../shared/erros';
import { proximoMes } from '../../pote/domain/pote';
import type { Conta, InstanciaConta } from '../domain/copiar-fixos';
import { gerarProximoMes } from '../domain/gerar-proximo-mes';
import { carregarParcelados } from '../../parcelados/http/repo';

const corpoConta = z.object({
  nome: z.string().min(1).max(60),
  valorPadrao: centavosOuZero,
  tipo: z.enum(['fixa', 'divida', 'temporaria']),
  variavel: z.boolean().default(false),
  diaVenc: z.number().int().min(1).max(31),
  dono: dono.default('casa'),
  inicio: competencia,
  fim: competencia.nullable().optional(),
});

export const contasRoutes = (db: Db): FastifyPluginAsync => async (app) => {
  // Tudo que pesa no mês: contas e parcelas.
  app.get('/months/:mes/bills', async (req) => {
    const { mes } = mesParams.parse(req.params);
    const contas = await db.query<any>(
      `select bi.id, b.id as "billId", b.nome, b.tipo, b.variavel, b.dono, b.dia_venc as "diaVenc", bi.valor, bi.estimada, bi.status,
              to_char(bi.pago_em,'YYYY-MM-DD') as "pagoEm"
       from bill_instances bi join bills b on b.id = bi.bill_id
       where bi.competencia = $1 and b.deleted_at is null order by b.dia_venc, b.nome`, [mes]);
    const dividas = await db.query<any>(
      `select d.id, d.descricao, p.nome as pessoa, d.dono, d.origem, d.vence, d.total, d.saldo from debts d join people p on p.id = d.person_id
       where d.deleted_at is null and coalesce(d.vence, d.origem) = $1 order by p.nome, d.created_at`, [mes]);
    const { planos, parcelas } = await carregarParcelados(db);
    const doMes = parcelas.filter((p) => p.competencia === mes);
    const porPlano = new Map(planos.map((p) => [p.id, p]));
    return {
      competencia: mes,
      contas: contas.rows.map((r) => ({ ...r, valor: n(r.valor) })),
      dividas: dividas.rows.map((d) => ({ ...d, total: n(d.total), saldo: n(d.saldo) })),
      parcelas: doMes.filter((p) => porPlano.has(p.planoId)).map((p) => ({
        planoId: p.planoId, descricao: porPlano.get(p.planoId)!.descricao, numero: p.numero,
        total: porPlano.get(p.planoId)!.nParcelas, rotulo: `${p.numero}/${porPlano.get(p.planoId)!.nParcelas}`,
        valor: p.valor, status: p.status, dono: porPlano.get(p.planoId)!.dono ?? 'casa',
      })),
    };
  });

  app.post('/bills', async (req, rep) => {
    const b = corpoConta.parse(req.body);
    const id = await db.tx(async (t) => {
      const r = await t.query<{ id: string }>(
        `insert into bills (nome, valor_padrao, tipo, variavel, dia_venc, dono, inicio, fim)
         values ($1,$2,$3,$4,$5,$6,$7,$8) returning id`,
        [b.nome, b.valorPadrao, b.tipo, b.variavel, b.diaVenc, b.dono, b.inicio, b.fim ?? null]);
      await t.query(
        `insert into bill_instances (bill_id, competencia, valor, estimada, status) values ($1,$2,$3,$4,$5)`,
        [r.rows[0]!.id, b.inicio, b.valorPadrao, b.variavel, b.variavel ? 'falta_valor' : 'aberta']);
      return r.rows[0]!.id;
    });
    return rep.code(201).send({ id });
  });

  app.patch('/bills/:id', async (req) => {
    const { id } = idParams.parse(req.params);
    const b = corpoConta.partial().parse(req.body);
    const r = await db.query(
      `update bills set nome = coalesce($2,nome), valor_padrao = coalesce($3,valor_padrao), dia_venc = coalesce($4,dia_venc),
         dono = coalesce($5,dono), fim = case when $6::boolean then $7 else fim end
       where id = $1 and deleted_at is null returning id`,
      [id, b.nome ?? null, b.valorPadrao ?? null, b.diaVenc ?? null, b.dono ?? null, b.fim !== undefined, b.fim ?? null]);
    if (!r.rows.length) throw naoEncontrado('Conta');
    return { id };
  });

  // Apaga a conta de todos os meses (exclusão lógica). Para tirar só de um mês, use DELETE /bill-instances/:id.
  app.delete('/bills/:id', async (req, rep) => {
    const { id } = idParams.parse(req.params);
    const r = await db.query(`update bills set deleted_at = now() where id = $1 and deleted_at is null returning id`, [id]);
    if (!r.rows.length) throw naoEncontrado('Conta');
    return rep.code(204).send();
  });

  // Informar o valor do mês, marcar como paga ou voltar para aberta.
  app.patch('/bill-instances/:id', async (req) => {
    const { id } = idParams.parse(req.params);
    const b = z.object({ valor: centavosOuZero.optional(), status: z.enum(['aberta', 'paga']).optional(), pagoEm: data.optional() }).parse(req.body);
    const r = await db.query<any>(
      `update bill_instances set
         valor = coalesce($2, valor),
         estimada = case when $2::bigint is not null then false else estimada end,
         status = case when $3::text = 'aberta' and coalesce($2::bigint, valor) = 0 then 'falta_valor'
                       when $3::text is not null then $3
                       when $2::bigint is not null and status = 'falta_valor' then 'aberta' else status end,
         pago_em = case when $3::text = 'paga' then coalesce($4::date, current_date)
                        when $3::text = 'aberta' then null else pago_em end
       where id = $1 returning id, valor, estimada, status`,
      [id, b.valor ?? null, b.status ?? null, b.pagoEm ?? null]);
    if (!r.rows.length) throw naoEncontrado('Conta do mês');
    return { ...r.rows[0], valor: n(r.rows[0].valor) };
  });

  app.delete('/bill-instances/:id', async (req, rep) => {
    const { id } = idParams.parse(req.params);
    const r = await db.query(`delete from bill_instances where id = $1 returning id`, [id]);
    if (!r.rows.length) throw naoEncontrado('Conta do mês');
    return rep.code(204).send();
  });

  // Botão "Gerar próximo mês": só roda quando você toca. Repetir não duplica.
  app.post('/months/:mes/generate-next', async (req) => {
    const { mes } = mesParams.parse(req.params);
    const destino = proximoMes(mes);
    return db.tx(async (t) => {
      const bills = (await t.query<any>(
        `select id, nome, tipo, variavel, valor_padrao, inicio, fim from bills where deleted_at is null`)).rows;
      const contas: Conta[] = bills.map((b) => ({
        id: b.id, nome: b.nome, tipo: b.tipo, variavel: b.variavel, valorPadrao: n(b.valor_padrao), inicio: b.inicio, fim: b.fim,
      }));
      const inst = (await t.query<any>(
        `select bill_id, competencia, valor, estimada, status from bill_instances where competencia in ($1,$2)`, [mes, destino])).rows;
      const instancias: InstanciaConta[] = inst.map((i) => ({
        contaId: i.bill_id, competencia: i.competencia, valor: n(i.valor), estimada: i.estimada, status: i.status,
      }));
      const { planos, parcelas } = await carregarParcelados(t);
      const r = gerarProximoMes(mes, contas, instancias, planos, parcelas);
      for (const c of r.contasNovas) {
        await t.query(
          `insert into bill_instances (bill_id, competencia, valor, estimada, status) values ($1,$2,$3,$4,$5)
           on conflict (bill_id, competencia) do nothing`,
          [c.contaId, c.competencia, c.valor, c.estimada, c.status]);
      }
      for (const p of r.parcelasNovas) {
        await t.query(
          `insert into installments (plan_id, numero, competencia, valor, status) values ($1,$2,$3,$4,'aberta')
           on conflict (plan_id, numero) do nothing`, [p.planoId, p.numero, p.competencia, p.valor]);
      }
      const nomes = new Map(contas.map((c) => [c.id, c.nome]));
      return {
        destino: r.destino,
        jaExistia: r.jaExistia,
        contasCriadas: r.contasNovas.map((c) => ({ nome: nomes.get(c.contaId), valor: c.valor, estimada: c.estimada, status: c.status })),
        parcelasCriadas: r.parcelasNovas.length,
        parcelasDoMes: r.parcelasDoMes,
      };
    });
  });
};
