import type { FastifyPluginAsync } from 'fastify';
import { n, type Db } from '../../../shared/db';
import { mesParams } from '../../../shared/schemas';
import { calcularPote, proximoMes, type Divisao, type Pessoa, type SaidaPote } from '../domain/pote';
import { mesAnterior } from '../../contas/domain/copiar-fixos';

export async function carregarPote(db: Db, mes: string): Promise<SaidaPote> {
  const seguinte = proximoMes(mes);
  const [ent, contas, tx, metas, def, cfg, divs] = await Promise.all([
    db.query<{ pessoa: Pessoa; valor: number }>(
      `select p.tipo as pessoa, i.valor from incomes i join people p on p.id = i.person_id
       where i.competencia = $1 and i.deleted_at is null and p.tipo in ('eu','ela')`, [mes]),
    db.query<{ valor: number; estimada: boolean; dono: 'casa' | 'eu' | 'ela' }>(
      `select bi.valor, bi.estimada, b.dono from bill_instances bi join bills b on b.id = bi.bill_id
         where bi.competencia = $1 and b.deleted_at is null
       union all
       select i.valor, false, p.dono from installments i join installment_plans p on p.id = i.plan_id
         where i.competencia = $1 and p.deleted_at is null`, [mes]),
    db.query<any>(
      `select valor, dono, status, to_char(data,'YYYY-MM-DD') as data, competencia from transactions
       where competencia in ($1,$2) and deleted_at is null`, [mes, seguinte]),
    db.query<{ s: number }>(`select coalesce(sum(valor),0) as s from goal_deposits where competencia = $1 and deleted_at is null`, [mes]),
    db.query<{ d: number }>(`select deficit_levado as d from month_closings where competencia = $1`, [mesAnterior(mes)]),
    db.query<{ divisao: Divisao }>(`select divisao from settings where id = 1`),
    db.query<{ dono: 'eu' | 'ela'; s: number }>(`select dono, sum(total) as s from debts where deleted_at is null and coalesce(vence, origem) = $1 group by dono`, [mes]),
  ]);
  return calcularPote({
    competencia: mes,
    entradas: ent.rows.map((r) => ({ pessoa: r.pessoa, valor: n(r.valor) })),
    contas: contas.rows.map((r) => ({ valor: n(r.valor), estimada: r.estimada, dono: r.dono })),
    transacoes: tx.rows.map((r) => ({ ...r, valor: n(r.valor) })),
    metasEu: n(metas.rows[0]?.s ?? 0),
    deficitAnterior: n(def.rows[0]?.d ?? 0),
    dividasDoMes: { eu: n(divs.rows.find((r) => r.dono === 'eu')?.s ?? 0), ela: n(divs.rows.find((r) => r.dono === 'ela')?.s ?? 0) },
    divisao: cfg.rows[0]?.divisao ?? 'meio',
  });
}

export const poteRoutes = (db: Db): FastifyPluginAsync => async (app) => {
  app.get('/months/:mes/pote', async (req) => {
    const { mes } = mesParams.parse(req.params);
    return { competencia: mes, pote: await carregarPote(db, mes) };
  });
};
