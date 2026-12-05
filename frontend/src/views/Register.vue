<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { register } from '../api'

const router = useRouter()
const loading = ref(false)
const form = reactive({ username: '', password: '', nickname: '' })

async function submit() {
  loading.value = true
  try {
    await register(form)
    ElMessage.success('注册成功，请登录')
    router.replace('/login')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-page">
    <el-card class="auth-card" shadow="never">
      <h2>注册电商智能购物助手</h2>
      <el-form @submit.prevent="submit">
        <el-form-item><el-input v-model="form.username" placeholder="用户名（3-50 个字符）" /></el-form-item>
        <el-form-item><el-input v-model="form.nickname" placeholder="昵称（可选）" /></el-form-item>
        <el-form-item><el-input v-model="form.password" type="password" show-password placeholder="密码（8-72 个字符）" /></el-form-item>
        <el-button type="primary" native-type="submit" :loading="loading" style="width:100%">注册</el-button>
      </el-form>
      <el-button link @click="router.push('/login')">已有账号？去登录</el-button>
    </el-card>
  </div>
</template>

<style scoped>
.auth-page { min-height: 100vh; display:flex; align-items:center; justify-content:center; background:#f5f6f8; }
.auth-card { width:380px; text-align:center; }
.auth-card h2 { margin: 0 0 24px; }
</style>
