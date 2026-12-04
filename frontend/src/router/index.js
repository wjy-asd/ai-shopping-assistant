import { createRouter, createWebHashHistory } from 'vue-router'
import MainLayout from '../layout/MainLayout.vue'
import { authState } from '../store/app'

// 定义路由：使用 hash 模式，避免后端部署时刷新 404
const router = createRouter({
  history: createWebHashHistory(),
  routes: [
    {
      path: '/',
      component: MainLayout,
      redirect: '/products',
      children: [
        { path: 'products', name: 'Products', component: () => import('../views/ProductList.vue'), meta: { title: '商品列表' } },
        { path: 'cart', name: 'Cart', component: () => import('../views/Cart.vue'), meta: { title: '购物车', requiresAuth: true } },
        { path: 'orders', name: 'Orders', component: () => import('../views/Orders.vue'), meta: { title: '我的订单', requiresAuth: true } },
        { path: 'logistics', name: 'Logistics', component: () => import('../views/Logistics.vue'), meta: { title: '物流查询', requiresAuth: true } },
        { path: 'chat', name: 'Chat', component: () => import('../views/Chat.vue'), meta: { title: '在线客服', requiresAuth: true } },
        { path: 'ai-audit', name: 'AiAudit', component: () => import('../views/AiAudit.vue'), meta: { title: 'AI 调用记录', requiresAuth: true } }
      ]
    },
    { path: '/login', name: 'Login', component: () => import('../views/Login.vue') },
    { path: '/register', name: 'Register', component: () => import('../views/Register.vue') }
  ]
})

router.beforeEach((to) => {
  if (to.meta.requiresAuth && !authState.token) return { name: 'Login', query: { redirect: to.fullPath } }
  if ((to.name === 'Login' || to.name === 'Register') && authState.token) return { name: 'Products' }
})

export default router
