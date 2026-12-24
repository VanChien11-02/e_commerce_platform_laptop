import { Clock, Plus, RefreshCw } from 'lucide-react'
import { useState } from 'react'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
import { mockStore } from '../../../shared/mock/mockStore'
import { STORE_BANK_INFO } from '../../../shared/mock/seedData'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import {
  Badge,
  Button,
  DataTable,
  ErrorBanner,
  Modal,
  MoneyText,
  OrderStatusPill,
  PaymentStatusPill,
  RefundStatusPill,
  SkuTag,
  useToast,
} from '../../../shared/ui'
import { formatDateTimeVN, formatTimeVN } from '../../../shared/utils/format'
import { getVnNow } from '../../../shared/utils/vnClock'
import { recordBankTransactionAction, runExpireOverdueQrAction } from '../api'
import { BankMatchModal } from '../components/BankMatchModal'
import { RefundModal } from '../components/RefundModal'
import type { BankTransaction, Order } from '../types'

export function AdminPaymentsPage() {
  useStoreVersion()
  const { user: admin } = useAuth()
  const { toast } = useToast()
  const [tab, setTab] = useState<'queue' | 'transactions'>('queue')
  const [matchingOrder, setMatchingOrder] = useState<Order | null>(null)
  const [refundTx, setRefundTx] = useState<BankTransaction | null>(null)
  const [newTxOpen, setNewTxOpen] = useState(false)
  const [bankRef, setBankRef] = useState('')
  const [amount, setAmount] = useState(17_600_000)
  const [content, setContent] = useState('')
  const [error, setError] = useState('')

  if (!admin) return null

  const state = mockStore.getState()
  const qrOrders = state.orders
    .filter(o => o.paymentMethod === 'QR')
    .sort((a, b) => {
      if (a.status === 'PENDING' && b.status !== 'PENDING') return -1
      if (a.status !== 'PENDING' && b.status === 'PENDING') return 1
      const ha = a.holdUntil ? new Date(a.holdUntil).getTime() : Infinity
      const hb = b.holdUntil ? new Date(b.holdUntil).getTime() : Infinity
      return ha - hb
    })

  const transactions = state.bankTransactions
  const unmatchedTxs = transactions.filter(tx => tx.status === 'UNMATCHED')

  const handleExpireNow = async () => {
    const count = await runExpireOverdueQrAction()
    toast(
      count > 0
        ? `Đã đóng ${count} đơn QR hết hạn giữ 30 phút và giải phóng tồn kho.`
        : 'Không có đơn QR nào quá hạn giữ tại thời điểm hiện tại.',
      count > 0 ? 'success' : 'info',
    )
  }

  const handleRecordStandaloneTx = async () => {
    setError('')
    try {
      const tx = await recordBankTransactionAction(admin.id, {
        receivingAccount: STORE_BANK_INFO.receivingAccount,
        bankReference: bankRef,
        amount: Number(amount),
        creditedAt: getVnNow().toISOString(),
        content,
      })
      setNewTxOpen(false)
      setBankRef('')
      setContent('')
      toast(`Đã lưu khoản ghi có ${tx.bankReference} (UNMATCHED).`, 'success')
    } catch (err) {
      setError(normalizeApiError(err).message)
    }
  }

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-extrabold text-slate-900">Đối soát QR &amp; Hoàn tiền thủ công</h1>
          <p className="mt-1 text-xs text-slate-500">
            Ưu tiên đơn QR có hạn giữ gần nhất. Lưu riêng mã giao dịch ngân hàng (chặn trùng) và quản lý hoàn tiền tối đa 1 lần / giao dịch.
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          <Button size="sm" variant="outline" onClick={() => void handleExpireNow()}>
            <RefreshCw size={14} /> Quét đơn QR hết hạn
          </Button>
          <Button size="sm" onClick={() => setNewTxOpen(true)}>
            <Plus size={14} /> Ghi nhận khoản thu bảng kê
          </Button>
        </div>
      </div>

      {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

      <div className="flex gap-2">
        <Button size="sm" variant={tab === 'queue' ? 'primary' : 'outline'} onClick={() => setTab('queue')}>
          Hàng đợi đơn QR ({qrOrders.length})
        </Button>
        <Button size="sm" variant={tab === 'transactions' ? 'primary' : 'outline'} onClick={() => setTab('transactions')}>
          Giao dịch ngân hàng &amp; Hoàn tiền ({transactions.length})
        </Button>
      </div>

      {tab === 'queue' ? (
        <DataTable
          rows={qrOrders}
          rowKey={o => o.id}
          empty="Chưa có đơn QR nào. Hãy đặt 1 đơn QR ở cửa hàng (giờ 10:00 VN) để thử đối soát."
          columns={[
            {
              key: 'order',
              header: 'Đơn / Nội dung CK',
              render: o => (
                <div>
                  <strong className="font-code text-slate-900">{o.orderCode}</strong>
                  <div className="mt-0.5 flex items-center gap-1.5 text-xs">
                    <SkuTag sku={o.transferCode ?? '—'} />
                    {o.reportedAt && <Badge tone="amber">Khách đã báo {formatTimeVN(o.reportedAt)}</Badge>}
                  </div>
                </div>
              ),
            },
            {
              key: 'skus',
              header: 'SKU',
              render: o => (
                <div className="space-y-0.5 text-xs">
                  {o.items.map(i => (
                    <div key={i.id}>
                      <SkuTag sku={i.sku} /> × {i.quantity}
                    </div>
                  ))}
                </div>
              ),
            },
            {
              key: 'amount',
              header: 'Cần thu',
              align: 'right',
              render: o => <MoneyText amount={o.totalDue} className="text-blue-700" />,
            },
            {
              key: 'hold',
              header: 'Hạn chuyển / Hạn giữ',
              render: o => (
                <div className="text-xs text-slate-600">
                  <div className="flex items-center gap-1">
                    <Clock size={12} /> Chuyển: <strong className="font-code">{o.payBy ? formatTimeVN(o.payBy) : '—'}</strong>
                  </div>
                  <div>
                    Giữ đến: <strong className="font-code text-amber-700">{o.holdUntil ? formatTimeVN(o.holdUntil) : '—'}</strong>
                  </div>
                </div>
              ),
            },
            {
              key: 'status',
              header: 'Trạng thái',
              render: o => (
                <div className="flex flex-col items-start gap-1">
                  <OrderStatusPill status={o.status} />
                  <PaymentStatusPill status={o.paymentStatus} />
                </div>
              ),
            },
            {
              key: 'action',
              header: 'Thao tác',
              align: 'right',
              render: o =>
                o.status === 'PENDING' || o.status === 'CANCELLED' ? (
                  <Button size="sm" variant={o.status === 'PENDING' ? 'primary' : 'outline'} onClick={() => setMatchingOrder(o)}>
                    {o.status === 'PENDING' ? 'Đối chiếu & Duyệt' : 'Ghi nhận tiền về muộn'}
                  </Button>
                ) : (
                  <span className="text-xs text-emerald-700 font-semibold">Đã đối chiếu</span>
                ),
            },
          ]}
        />
      ) : (
        <DataTable
          rows={transactions}
          rowKey={tx => tx.id}
          empty="Chưa có giao dịch ngân hàng nào được ghi nhận từ bảng kê mẫu."
          columns={[
            {
              key: 'ref',
              header: 'Mã GD Ngân hàng',
              render: tx => (
                <div>
                  <code className="font-code font-bold text-slate-900">{tx.bankReference}</code>
                  <p className="text-[11px] text-slate-500">{tx.receivingAccount}</p>
                </div>
              ),
            },
            {
              key: 'content',
              header: 'Nội dung & Ghi chú',
              render: tx => (
                <div className="text-xs">
                  <p className="font-code font-semibold text-slate-800">{tx.content || '—'}</p>
                  {tx.note && <p className="text-slate-500 mt-0.5">{tx.note}</p>}
                </div>
              ),
            },
            {
              key: 'amount',
              header: 'Thực nhận',
              align: 'right',
              render: tx => <MoneyText amount={tx.amount} className="text-slate-900" />,
            },
            {
              key: 'matched',
              header: 'Khớp đơn',
              render: tx => {
                const matched = tx.orderId ? state.orders.find(o => o.id === tx.orderId) : null
                return matched ? (
                  <Badge tone="blue">{matched.orderCode}</Badge>
                ) : (
                  <Badge tone="amber">UNMATCHED</Badge>
                )
              },
            },
            {
              key: 'refund',
              header: 'Hoàn tiền',
              render: tx => (
                <div className="space-y-0.5 text-xs">
                  <RefundStatusPill status={tx.refundStatus} />
                  {tx.refundAmount > 0 && (
                    <div className="text-[11px] text-slate-600">
                      <MoneyText amount={tx.refundAmount} /> {tx.refundReference ? `· ${tx.refundReference}` : ''}
                    </div>
                  )}
                </div>
              ),
            },
            {
              key: 'time',
              header: 'Giờ ghi có',
              render: tx => <span className="text-xs text-slate-500">{formatDateTimeVN(tx.creditedAt)}</span>,
            },
            {
              key: 'action',
              header: 'Thao tác',
              align: 'right',
              render: tx =>
                tx.refundStatus === 'REFUNDED' ? (
                  <span className="text-xs text-slate-400">Đã khóa chứng từ</span>
                ) : (
                  <Button size="sm" variant="outline" onClick={() => setRefundTx(tx)}>
                    Xử lý hoàn
                  </Button>
                ),
            },
          ]}
        />
      )}

      {matchingOrder && (
        <BankMatchModal
          key={matchingOrder.id}
          order={matchingOrder}
          unmatchedTxs={unmatchedTxs}
          adminId={admin.id}
          onClose={() => setMatchingOrder(null)}
          onSuccess={msg => toast(msg, 'success')}
        />
      )}

      {refundTx && (
        <RefundModal
          key={refundTx.id}
          tx={refundTx}
          adminId={admin.id}
          onClose={() => setRefundTx(null)}
          onSuccess={msg => toast(msg, 'success')}
        />
      )}

      <Modal open={newTxOpen} onClose={() => { setNewTxOpen(false); setError('') }} title="Ghi nhận giao dịch từ bảng kê mẫu">
        <div className="space-y-3 text-xs">
          {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}
          <div>
            <label className="mb-1 block font-semibold text-slate-700">Mã giao dịch ngân hàng *</label>
            <input
              value={bankRef}
              onChange={e => setBankRef(e.target.value.toUpperCase())}
              placeholder="BANK02"
              className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm uppercase"
            />
          </div>
          <div>
            <label className="mb-1 block font-semibold text-slate-700">Số tiền ghi có (VND) *</label>
            <input
              type="number"
              value={amount}
              onChange={e => setAmount(Number(e.target.value))}
              className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
          <div>
            <label className="mb-1 block font-semibold text-slate-700">Nội dung chuyển khoản</label>
            <input
              value={content}
              onChange={e => setContent(e.target.value)}
              placeholder="LT1042 hoặc sai nội dung..."
              className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <Button variant="outline" onClick={() => setNewTxOpen(false)}>
              Hủy
            </Button>
            <Button onClick={() => void handleRecordStandaloneTx()}>Lưu giao dịch</Button>
          </div>
        </div>
      </Modal>
    </div>
  )
}
