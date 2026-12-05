<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { login } from '../api'
import { setAuth } from '../store/app'

const router = useRouter()
const route = useRoute()
const loading = ref(false)
const form = reactive({ username: '', password: '' })

async function submit() {
  loading.value = true
  try {
    const data = await login(form)
    setAuth(data)
    ElMessage.success('登录成功')
    router.replace(String(route.query.redirect || '/products'))
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-page">
    <el-card class="auth-card" shadow="never">
      <h2>登录电商智能购物助手</h2>
      <el-form @submit.prevent="submit">
        <el-form-item><el-input v-model="form.username" placeholder="用户名" /></el-form-item>
        <el-form-item><el-input v-model="form.password" type="password" show-password placeholder="密码" /></el-form-item>
        <el-button type="primary" native-type="submit" :loading="loading" style="width:100%">登录</el-button>
      </el-form>
      <el-button link @click="router.push('/register')">还没有账号？去注册</el-button>
    </el-card>
  </div>
</template>

<style scoped>
.auth-page { min-height: 100vh; display:flex; align-items:center; justify-content:center; background:#f5f6f8; }
.auth-card { width:380px; text-align:center; }
.auth-card h2 { margin: 0 0 24px; }
</style>
