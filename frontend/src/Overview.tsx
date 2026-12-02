import { Activity, Archive, ArrowDownLeft, ArrowUpRight, Boxes, CircleAlert, ClipboardList, SlidersHorizontal } from 'lucide-react'
import { formatDate, formatNumber, movementLabels, useResource, type Movement, type Overview } from './api'
import { Feedback, Panel, Table } from './ui'

export function SignedQuantity({ movement }: { movement: Movement }) {
  return <span className={movement.quantity > 0 ? 'positive quantity' : 'negative quantity'}>
    {movement.quantity > 0 ? '+' : '−'}{formatNumber(Math.abs(movement.quantity))}
  </span>
}

export function MovementIcon({ movement }: { movement: Movement }) {
  const Icon = movement.type === 'ENTRADA' ? ArrowDownLeft : movement.type === 'SAIDA' ? ArrowUpRight : SlidersHorizontal
  return <span className={'activity-icon ' + movement.type.toLowerCase()}><Icon size={17} aria-hidden="true" /></span>
}

export function Dashboard() {
  const { data, error, loading } = useResource<Overview>('/overview')
  if (!data) return <Feedback loading={loading} error={error} />
  const metrics = [
    { title: 'Produtos cadastrados', value: data.products, Icon: Boxes, color: 'violet', href: '#/produtos' },
    { title: 'Precisam de reposição', value: data.lowStock, Icon: CircleAlert, color: 'amber', href: '#/produtos/baixo' },
    { title: 'Pedidos em aberto', value: data.openOrders, Icon: ClipboardList, color: 'blue', href: '#/pedidos' },
    { title: 'Movimentações', value: data.movements, Icon: Activity, color: 'teal', href: '#/movimentacoes' },
  ]
  return <>
    <div className="metrics">
      {metrics.map(({ title, value, Icon, color, href }) => <a href={href} className="metric" key={title}>
        <span className={'metric-icon ' + color}><Icon size={22} aria-hidden="true" /></span>
        <span className="metric-label">{title}</span><strong>{formatNumber(value)}</strong>
      </a>)}
    </div>
    <div className="dashboard-grid">
      <Panel title="Atenção à reposição" subtitle="Produtos no estoque mínimo ou abaixo dele."
        action={<a className="text-action" href="#/produtos/baixo">Ver todos</a>}>
        {data.needRestock.length ? <Table headers={['Produto', 'Saldo', 'Mínimo']}>
          {data.needRestock.map(product => <tr key={product.id}>
            <td><div className="cell-item"><span className="product-icon"><Archive size={17} aria-hidden="true" /></span>
              <div><strong>{product.name}</strong><small>{product.sku}</small></div></div></td>
            <td><span className="badge amber">{formatNumber(product.balance)} {product.unit}</span></td>
            <td>{formatNumber(product.minimum)} {product.unit}</td>
          </tr>)}
        </Table> : <Feedback empty="Todos os produtos estão acima do mínimo." />}
      </Panel>
      <Panel title="Movimentações recentes" subtitle="Últimos registros do estoque."
        action={<a className="text-action" href="#/movimentacoes">Ver histórico</a>}>
        {data.recentMovements.length ? <ul className="activity-list">
          {data.recentMovements.map(movement => <li key={movement.id}>
            <MovementIcon movement={movement} />
            <div><strong>{movement.productName}</strong>
              <small>{movementLabels[movement.type]} · {formatDate(movement.createdAt)}</small></div>
            <SignedQuantity movement={movement} />
          </li>)}
        </ul> : <Feedback empty="Ainda não há movimentações." />}
      </Panel>
    </div>
  </>
}
