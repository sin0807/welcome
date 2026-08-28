<template>
  <div class="auth-page">
    <el-card class="auth-card">
      <template #header>
        <div class="card-header">
          <h2>登录</h2>
          <span class="sub">登录后默认可访问资源 A；资源 B 仅 VIP 角色可访问</span>
        </div>
      </template>

      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
        @submit.prevent="onSubmit"
      >
        <el-form-item label="用户名" prop="username">
          <el-input
            v-model="form.username"
            placeholder="用户名"
            clearable
            @input="errorMessage = ''"
          />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input
            v-model="form.password"
            type="password"
            placeholder="密码"
            show-password
            @keyup.enter="onSubmit"
          />
        </el-form-item>

        <el-button
          type="primary"
          class="submit-btn"
          :loading="submitting"
          @click="onSubmit"
        >
          登录
        </el-button>
      </el-form>

      <el-alert
        v-if="errorMessage"
        type="error"
        :closable="false"
        show-icon
        class="result-alert"
      >
        {{ errorMessage }}
      </el-alert>

      <!-- 演示用测试账号：方便面试官直接体验"VIP 可访问资源 B"的对比效果 -->
      <el-alert type="info" :closable="false" class="demo-account">
        <template #title>演示用测试账号（VIP）</template>
        用户名：<b>vip_demo</b>　密码：<b>Vip@123456</b>
      </el-alert>

      <div class="auth-links">
        还没有账号？
        <router-link :to="{ name: 'register' }">去注册（含 AI 用户名审核）</router-link>
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'

const router = useRouter()
const auth = useAuthStore()

const formRef = ref()
const form = reactive({ username: '', password: '' })
const submitting = ref(false)
const errorMessage = ref('')

const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

async function onSubmit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  submitting.value = true
  errorMessage.value = ''
  try {
    await auth.login(form.username.trim(), form.password)
    router.push({ name: 'dashboard' })
  } catch (e) {
    const data = e.response?.data || {}
    errorMessage.value = data.message || '登录失败，请稍后再试'
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.auth-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #eef2f7 0%, #dfe6f0 100%);
  padding: 24px;
}
.auth-card {
  width: 100%;
  max-width: 440px;
}
.card-header h2 {
  margin: 0;
}
.card-header .sub {
  font-size: 13px;
  color: #909399;
}
.submit-btn {
  width: 100%;
  margin-top: 4px;
}
.result-alert,
.demo-account {
  margin-top: 16px;
}
.auth-links {
  margin-top: 16px;
  font-size: 13px;
  color: #606266;
  text-align: center;
}
</style>
