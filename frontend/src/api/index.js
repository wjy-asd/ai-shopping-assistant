import request from './request'

// 商品相关接口
export const getProducts = (params) => request.get('/api/products', { params })
export const getProduct = (id) => request.get(`/api/products/${id}`)
export const register = (data) => request.post('/api/auth/register', data)
export const login = (data) => request.post('/api/auth/login', data)

// 购物车相关接口
export const getCart = () => request.get('/api/cart')
export const addToCart = (data) => request.post('/api/cart', data)
export const updateCart = (id, data) => request.put(`/api/cart/${id}`, data)
export const removeCart = (id) => request.delete(`/api/cart/${id}`)
export const clearCart = () => request.delete('/api/cart')
// 订单相关接口
export const checkoutOrder = (idempotencyKey = (crypto.randomUUID?.() || `${Date.now()}-${Math.random()}`)) =>
  request.post('/api/order/checkout', null, { headers: { 'Idempotency-Key': idempotencyKey } })
export const getOrders = () => request.get('/api/order')
export const getOrder = (orderNo) => request.get(`/api/order/${orderNo}`)
export const cancelOrder = (orderNo) => request.post(`/api/order/${orderNo}/cancel`)
// 模拟支付接口：金额始终使用订单接口返回的后端金额
export const getPayment = (paymentNo) => request.get(`/api/payment/${paymentNo}`)
export const confirmPayment = (paymentNo, data) => request.post(`/api/payment/${paymentNo}/confirm`, data)
export const getAiAudit = (params) => request.get('/api/ai-audit', { params })

// 物流相关接口
export const getLogistics = (orderNo) => request.get(`/api/logistics/${orderNo}`)
export const getUserLogistics = () => request.get('/api/logistics/user')

// AI 智能客服接口
export const chat = (data) => request.post('/xiaogou/chat', data)
export const executeAiConfirmation = (challengeId, data) =>
  request.post(`/api/ai/confirmations/${encodeURIComponent(challengeId)}/execute`, data)
export const rejectAiConfirmation = (challengeId, data) =>
  request.post(`/api/ai/confirmations/${encodeURIComponent(challengeId)}/reject`, data)
export const basicChat = (data) => request.post('/xiaogou/basic/chat', data)
export const promptChat = (data) => request.post('/xiaogou/prompt/chat', data)
export const rag = (data) => request.post('/xiaogou/rag', data)
