import { reactive } from 'vue'

export const authState = reactive({
  token: localStorage.getItem('aixiaogou_token') || '',
  user: JSON.parse(localStorage.getItem('aixiaogou_user') || 'null')
})

export function setAuth(data) {
  authState.token = data.token
  authState.user = data
  localStorage.setItem('aixiaogou_token', data.token)
  localStorage.setItem('aixiaogou_user', JSON.stringify(data))
}

export function clearAuth() {
  authState.token = ''
  authState.user = null
  localStorage.removeItem('aixiaogou_token')
  localStorage.removeItem('aixiaogou_user')
}

// 全局状态：cartVersion 用于跨页面触发购物车刷新
export const appState = reactive({
  cartVersion: 0
})

// 购物车数据发生变化时调用，通知购物车页面重新加载
export function bumpCart() {
  appState.cartVersion++
}
