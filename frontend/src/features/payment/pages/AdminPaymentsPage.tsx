import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Clock, Plus, RefreshCw, Search } from 'lucide-react'
import { useEffect, useState } from 'react'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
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
import {
  fetchAdminBankTransactions,
  fetchAdminQrOrders,
  recordBankTransactionAction,
  runExpireOverdueQrAction,
} from '../api'
import { BankMatchModal } from '../components/BankMatchModal'
import { RefundModal } from '../components/RefundModal'
import {
  describeVerifyOutcome,
  getAdminQrActionConfig,
  resolveDefaultCreditedAtIso,
} from '../paymentViewModel'
import type {
  BankTransaction,
  BankTransactionStatus,
  OrderStatus,
  PaymentStatus,
  QrOrderQueueItem,
  RefundStatus,
} from '../types'

export function AdminPaymentsPage() {
  const storeVersion = useStoreVersion()
  const { user: admin } = useAuth()
  const { toast } = useToast()
  const queryClient = useQueryClient()

  const [tab, setTab] = useState<'queue' | 'transactions'>('queue')
  const [orderStatusFilter, setOrderStatusFilter] = useState<'ALL' | OrderStatus>('ALL')
  const [paymentStatusFilter, setPaymentStatusFilter] = useState<'ALL' | PaymentStatus>('ALL')
  const [txStatusFilter, setTxStatusFilter] = useState<'ALL' | BankTransactionStatus>('ALL')
  const [txRefundFilter, setTxRefundFilter] = useState<'ALL' | RefundStatus>('ALL')
  const [txKeyword, setTxKeyword] = useState('')
  const [debouncedKeyword, setDebouncedKeyword] = useState('')

  const [matchingOrder, setMatchingOrder] = useState<QrOrderQueueItem | null>(null)
  const [refundTx, setRefundTx] = useState<BankTransaction | null>(null)
  const [newTxOpen, setNewTxOpen] = useState(false)
  const [receivingAccount, setReceivingAccount] = useState(STORE_BANK_INFO.receivingAccount)
  const [bankRef, setBankRef] = useState('')
  const [amount, setAmount] = useState('17600000')
  const [content, setContent] = useState('')
  const [note, setNote] = useState('')
  const [error, setError] = useState('')
  const [modalError, setModalError] = useState('')

  const useMock = isModuleMockEnabled('payment')
  const mockVersion = useMock ? storeVersion : 0

  useEffect(() => {
    const trimmed = txKeyword.trim()
    if (useMock) {
      setDebouncedKeyword(trimmed)
      return
    }
    const timer = window.setTimeout(() => setDebouncedKeyword(trimmed), 250)
    return () => window.clearTimeout(timer)
  }, [txKeyword, useMock])

  const {
    data: qrOrders = [],
    isLoading: loadingOrders,
    error: ordersError,
  } = useQuery({
    queryKey: ['payment', 'admin', 'orders', orderStatusFilter, paymentStatusFilter, mockVersion],
    queryFn: () =>
      fetchAdminQrOrders({
        status: orderStatusFilter === 'ALL' ? undefined : orderStatusFilter,
        paymentStatus: paymentStatusFilter === 'ALL' ? undefined : paymentStatusFilter,
      }),
    enabled: Boolean(admin),
  })

  const {
    data: allQrOrders = [],
  } = useQuery({
    queryKey: ['payment', 'admin', 'orders', 'ALL', 'ALL', mockVersion],
    queryFn: () => fetchAdminQrOrders(),
    enabled: Boolean(admin) && (orderStatusFilter !== 'ALL' || paymentStatusFilter !== 'ALL'),
  })

  const {
    data: transactions = [],
    isLoading: loadingTxs,
    error: txsError,
  } = useQuery({
    queryKey: ['payment', 'admin', 'transactions', txStatusFilter, txRefundFilter, debouncedKeyword, mockVersion],
    queryFn: () =>
      fetchAdminBankTransactions({
        status: txStatusFilter === 'ALL' ? undefined : txStatusFilter,
        refundStatus: txRefundFilter === 'ALL' ? undefined : txRefundFilter,
        keyword: debouncedKeyword || undefined,
      }),
    enabled: Boolean(admin),
  })

  const { data: unmatchedTxs = [] } = useQuery({
    queryKey: ['payment', 'admin', 'transactions', 'unmatched', mockVersion],
    queryFn: () => fetchAdminBankTransactions({ status: 'UNMATCHED' }),
    enabled: Boolean(admin),
  })

  const refreshPaymentData = async () => {
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: ['payment'] }),
      queryClient.invalidateQueries({ queryKey: ['orders'] }),
      queryClient.invalidateQueries({ queryKey: ['inventory'] }),
    ])
  }

  const expireMutation = useMutation({
    mutationFn: () => runExpireOverdueQrAction(),
    onSuccess: async result => {
      setError('')
      await refreshPaymentData()
      toast(
        result.expiredCount > 0
          ? `Đã đóng ${result.expiredCount} đơn QR hết hạn giữ 30 phút và giải phóng tồn kho.`
          : 'Không có đơn QR nào quá hạn giữ tại thời điểm hiện tại.',
        result.expiredCount > 0 ? 'success' : 'info',
      )
    },
    onError: err => {
      setError(normalizeApiError(err).message)
    },
  })

  const recordTxMutation = useMutation({
    mutationFn: () => {
      const parsedAmount = Number(amount)
      return recordBankTransactionAction(admin!.id, {
        receivingAccount,
        bankReference: bankRef,
        amount: parsedAmount,
        creditedAt: resolveDefaultCreditedAtIso(useMock),
        content,
        note,
      })
    },
    onSuccess: async tx => {
      setModalError('')
      setNewTxOpen(false)
      setBankRef('')
      setContent('')
      setNote('')
      await refreshPaymentData()
      toast(`Đã lưu khoản ghi có ${tx.bankReference} (UNMATCHED).`, 'success')
    },
    onError: err => {
      setModalError(normalizeApiError(err).message)
    },
  })

  if (!admin) return null

  const orderCodeMap = new Map<number, string>()
  for (const o of orderStatusFilter === 'ALL' && paymentStatusFilter === 'ALL' ? qrOrders : allQrOrders) {
    orderCodeMap.set(o.orderId, o.orderCode)
  }

  const loadError = tab === 'queue' ? ordersError : txsError

  const handleRecordStandaloneTx = () => {
    if (recordTxMutation.isPending) return
    setModalError('')
    const parsedAmount = Number(amount)
    if (!receivingAccount.trim()) {
      setModalError('Tài khoản nhận không được để trống.')
      return
    }
    if (!bankRef.trim()) {
      setModalError('Mã giao dịch ngân hàng không được để trống.')
      return
    }
    if (!Number.isInteger(parsedAmount) || parsedAmount <= 0) {
      setModalError('Số tiền ghi có phải là số nguyên VND lớn hơn 0.')
      return
    }
    recordTxMutation.mutate()
  }

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-extrabold text-slate-900">Đối soát QR &amp; Hoàn tiền thủ công</h1>
          <p className="mt-1 text-xs text-slate-500">
            Ưu tiên đơn QR có hạn giữ gần nhất. Lưu riêng mã giao dịch ngân hàng (chặn trùng) và quản lý hoàn tiền tối
            đa 1 lần / giao dịch.
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          <Button
            size="sm"
            variant="outline"
            disabled={expireMutation.isPending}
            onClick={() => {
              if (!expireMutation.isPending) expireMutation.mutate()
            }}
          >
            <RefreshCw size={14} /> {expireMutation.isPending ? 'Đang quét…' : 'Quét đơn QR hết hạn'}
          </Button>
          <Button
            size="sm"
            onClick={() => {
              setModalError('')
              setNewTxOpen(true)
            }}
          >
            <Plus size={14} /> Ghi nhận khoản thu bảng kê
          </Button>
        </div>
      </div>

      {loadError && <ErrorBanner message={normalizeApiError(loadError).message} />}
      {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex gap-2">
          <Button size="sm" variant={tab === 'queue' ? 'primary' : 'outline'} onClick={() => setTab('queue')}>
            Hàng đợi đơn QR ({qrOrders.length})
          </Button>
          <Button
            size="sm"
            variant={tab === 'transactions' ? 'primary' : 'outline'}
            onClick={() => setTab('transactions')}
          >
            Giao dịch ngân hàng &amp; Hoàn tiền ({transactions.length})
          </Button>
        </div>

        {tab === 'queue' ? (
          <div className="flex flex-wrap items-center gap-2">
            <div className="flex flex-wrap gap-1.5">
              {(['ALL', 'PENDING', 'CONFIRMED', 'CANCELLED'] as const).map(st => (
                <Button
                  key={st}
                  size="sm"
                  variant={orderStatusFilter === st ? 'primary' : 'outline'}
                  onClick={() => setOrderStatusFilter(st)}
                >
                  {st === 'ALL' ? 'Tất cả' : st}
                </Button>
              ))}
            </div>
            <select
              aria-label="Lọc trạng thái thanh toán QR"
              value={paymentStatusFilter}
              onChange={e => setPaymentStatusFilter(e.target.value as 'ALL' | PaymentStatus)}
              className="rounded-xl border border-slate-300 bg-white px-2.5 py-1.5 text-xs"
            >
              <option value="ALL">Mọi thanh toán QR</option>
              <option value="UNPAID">UNPAID</option>
              <option value="PENDING_VERIFICATION">PENDING_VERIFICATION</option>
              <option value="REVIEW_REQUIRED">REVIEW_REQUIRED</option>
              <option value="PAID">PAID</option>
              <option value="EXPIRED">EXPIRED</option>
            </select>
          </div>
        ) : (
          <div className="flex flex-wrap items-center gap-2">
            <div className="relative min-w-[200px]">
              <Search size={14} className="pointer-events-none absolute top-2.5 left-2.5 text-slate-400" />
              <input
                value={txKeyword}
                onChange={e => setTxKeyword(e.target.value)}
                placeholder="Tìm mã GD, nội dung, mã hoàn..."
                className="w-full rounded-xl border border-slate-300 bg-white py-1.5 pr-3 pl-8 text-xs focus:border-blue-500 focus:outline-none"
              />
            </div>
            <select
              aria-label="Lọc trạng thái khớp"
              value={txStatusFilter}
              onChange={e => setTxStatusFilter(e.target.value as 'ALL' | BankTransactionStatus)}
              className="rounded-xl border border-slate-300 bg-white px-2.5 py-1.5 text-xs"
            >
              <option value="ALL">Mọi khớp đơn</option>
              <option value="UNMATCHED">UNMATCHED</option>
              <option value="VERIFIED">VERIFIED</option>
            </select>
            <select
              aria-label="Lọc trạng thái hoàn tiền"
              value={txRefundFilter}
              onChange={e => setTxRefundFilter(e.target.value as 'ALL' | RefundStatus)}
              className="rounded-xl border border-slate-300 bg-white px-2.5 py-1.5 text-xs"
            >
              <option value="ALL">Mọi hoàn tiền</option>
              <option value="NONE">NONE</option>
              <option value="PENDING">PENDING</option>
              <option value="REFUNDED">REFUNDED</option>
            </select>
          </div>
        )}
      </div>

      {tab === 'queue' ? (
        loadingOrders ? (
          <p role="status" className="text-sm text-slate-500">
            Đang tải hàng đợi đơn QR…
          </p>
        ) : (
          <DataTable
            rows={qrOrders}
            rowKey={o => o.orderId}
            empty="Chưa có đơn QR nào phù hợp bộ lọc hiện tại."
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
                header: 'Tiền đơn / Đã thu',
                align: 'right',
                render: o => (
                  <div className="space-y-0.5 text-xs">
                    <MoneyText amount={o.totalDue} className="text-blue-700" />
                    {o.money.received > 0 && (
                      <div className="text-[11px] text-emerald-700">
                        Đã thu: <MoneyText amount={o.money.received} />
                      </div>
                    )}
                    {o.money.refundPending > 0 && (
                      <div className="text-[11px] text-amber-700">
                        Chờ hoàn: <MoneyText amount={o.money.refundPending} />
                      </div>
                    )}
                    {o.money.refunded > 0 && (
                      <div className="text-[11px] text-slate-500">
                        Đã hoàn: <MoneyText amount={o.money.refunded} />
                      </div>
                    )}
                  </div>
                ),
              },
              {
                key: 'hold',
                header: 'Hạn chuyển / Hạn giữ',
                render: o => (
                  <div className="text-xs text-slate-600">
                    <div className="flex items-center gap-1">
                      <Clock size={12} /> Chuyển:{' '}
                      <strong className="font-code">{o.payBy ? formatTimeVN(o.payBy) : '—'}</strong>
                    </div>
                    <div>
                      Giữ đến:{' '}
                      <strong className="font-code text-amber-700">{o.holdUntil ? formatTimeVN(o.holdUntil) : '—'}</strong>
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
                render: o => {
                  const action = getAdminQrActionConfig(o)
                  return (
                    <Button size="sm" variant={action.variant} onClick={() => setMatchingOrder(o)}>
                      {action.label}
                    </Button>
                  )
                },
              },
            ]}
          />
        )
      ) : loadingTxs ? (
        <p role="status" className="text-sm text-slate-500">
          Đang tải danh sách giao dịch ngân hàng…
        </p>
      ) : (
        <DataTable
          rows={transactions}
          rowKey={tx => tx.id}
          empty="Chưa có giao dịch ngân hàng nào phù hợp bộ lọc hiện tại."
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
              render: tx =>
                tx.orderId ? (
                  <Badge tone="blue">{orderCodeMap.get(tx.orderId) ?? `#${tx.orderId}`}</Badge>
                ) : (
                  <Badge tone="amber">UNMATCHED</Badge>
                ),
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
          key={matchingOrder.orderId}
          order={matchingOrder}
          unmatchedTxs={unmatchedTxs}
          adminId={admin.id}
          defaultReceivingAccount={STORE_BANK_INFO.receivingAccount}
          useMockClock={useMock}
          onClose={() => setMatchingOrder(null)}
          onDataChanged={refreshPaymentData}
          onVerified={result => {
            const feedback = describeVerifyOutcome(result)
            toast(feedback.message, feedback.tone)
          }}
        />
      )}

      {refundTx && (
        <RefundModal
          key={refundTx.id}
          tx={refundTx}
          adminId={admin.id}
          onClose={() => setRefundTx(null)}
          onSuccess={async updated => {
            await refreshPaymentData()
            toast(
              `Đã cập nhật trạng thái hoàn tiền (${updated.refundStatus}) cho giao dịch ${updated.bankReference}.`,
              'success',
            )
          }}
        />
      )}

      <Modal
        open={newTxOpen}
        onClose={() => {
          if (recordTxMutation.isPending) return
          setNewTxOpen(false)
          setModalError('')
        }}
        title="Ghi nhận giao dịch từ bảng kê mẫu"
      >
        <div className="space-y-3 text-xs">
          {modalError && <ErrorBanner message={modalError} onDismiss={() => setModalError('')} />}
          <div>
            <label className="mb-1 block font-semibold text-slate-700">Tài khoản nhận *</label>
            <input
              value={receivingAccount}
              disabled={recordTxMutation.isPending}
              onChange={e => setReceivingAccount(e.target.value)}
              className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
          <div>
            <label className="mb-1 block font-semibold text-slate-700">Mã giao dịch ngân hàng *</label>
            <input
              value={bankRef}
              disabled={recordTxMutation.isPending}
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
              disabled={recordTxMutation.isPending}
              onChange={e => setAmount(e.target.value)}
              className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
          <div>
            <label className="mb-1 block font-semibold text-slate-700">Nội dung chuyển khoản</label>
            <input
              value={content}
              disabled={recordTxMutation.isPending}
              onChange={e => setContent(e.target.value)}
              placeholder="LT1042 hoặc sai nội dung..."
              className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
          <div>
            <label className="mb-1 block font-semibold text-slate-700">Ghi chú (tùy chọn)</label>
            <input
              value={note}
              disabled={recordTxMutation.isPending}
              onChange={e => setNote(e.target.value)}
              placeholder="Ghi chú đối soát bảng kê..."
              className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <Button
              variant="outline"
              disabled={recordTxMutation.isPending}
              onClick={() => {
                setModalError('')
                setNewTxOpen(false)
              }}
            >
              Hủy
            </Button>
            <Button disabled={recordTxMutation.isPending} onClick={handleRecordStandaloneTx}>
              {recordTxMutation.isPending ? 'Đang lưu…' : 'Lưu giao dịch'}
            </Button>
          </div>
        </div>
      </Modal>
    </div>
  )
}
