<template>
  <div class="auth-page">
    <el-card class="auth-card">
      <template #header>
        <div class="card-header">
          <h2>注册新账号</h2>
          <span class="sub">注册名会先经过 AI 违规判断，请稍候</span>
        </div>
      </template>

      <!-- ★ 检测中：LLM 判断的实时反馈（不是提交后无提示的黑盒） -->
      <div v-if="status === 'checking'" class="checking-box">
        <el-icon class="is-loading" :size="30"><Loading /></el-icon>
        <div class="checking-title">正在用 AI 审核用户名…</div>
        <div class="checking-sub">{{ checkingHint }}</div>
      </div>

      <template v-else>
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
              placeholder="2-20 位字母 / 数字 / 下划线 / 中文"
              maxlength="20"
              clearable
              @input="resetResult"
            />
            <div class="field-tip">提交后将对注册名调用 LLM 判断是否包含违规内容</div>
          </el-form-item>

          <el-form-item label="密码" prop="password">
            <el-input
              v-model="form.password"
              type="password"
              placeholder="至少 8 位"
              maxlength="64"
              show-password
            />
          </el-form-item>

          <el-form-item label="确认密码" prop="confirm">
            <el-input
              v-model="form.confirm"
              type="password"
              placeholder="再次输入密码"
              maxlength="64"
              show-password
            />
          </el-form-item>

          <el-button
            type="primary"
            class="submit-btn"
            :loading="submitting"
            @click="onSubmit"
          >
            注册
          </el-button>
        </el-form>

        <!-- 疑似违规：显示 LLM 给出的原因 -->
        <el-alert
          v-if="status === 'flagged'"
          type="error"
          :closable="false"
          show-icon
          class="result-alert"
        >
          <template #title>注册名疑似违规，无法注册</template>
          {{ flagReason }}
        </el-alert>

        <!-- 降级放行：LLM 故障时后端按 fail-open 策略放行并标记 PENDING_REVIEW -->
        <el-alert
          v-if="status === 'degraded'"
          type="warning"
          :closable="false"
          show-icon
          class="result-alert"
        >
          <template #title>审核服务暂时不可用，已按降级策略放行</template>
          账号已创建并标记为「待人工复核」（PENDING_REVIEW），即将进入系统…
        </el-alert>

        <!-- 通过：自动登录进入 Dashboard -->
        <el-alert
          v-if="status === 'passed'"
          type="success"
          :closable="false"
          show-icon
          class="result-alert"
        >
          <template #title>用户名审核通过，注册成功</template>
          正在进入系统…
        </el-alert>

        <el-alert
          v-if="status === 'error'"
          type="error"
          :closable="false"
          show-icon
          class="result-alert"
        >
          <template #title>注册失败</template>
          {{ errorMessage }}
        </el-alert>
      </template>

      <div class="auth-links">
        已有账号？
        <router-link :to="{ name: 'login' }">去登录</router-link>
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { reactive, ref, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import { Loading } from '@element-plus/icons-vue'
import { useAuthStore } from '../stores/auth'

const router = useRouter()
const auth = useAuthStore()

const formRef = ref()
const form = reactive({ username: '', password: '', confirm: '' })
const submitting = ref(false)

// 注册流程状态机：idle → checking → passed | flagged | degraded | error
const status = ref('idle')
const flagReason = ref('')
const errorMessage = ref('')

const HINTS = [
  '正在连接审核服务…',
  'AI 正在判断是否包含违规内容…',
  '即将完成，请稍候…'
]
const hintIndex = ref(0)
const checkingHint = ref(HINTS[0])
let hintTimer = null

const rules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    {
      pattern: /^[a-zA-Z0-9_\u4e00-\u9fa5]{2,20}$/,
      message: '用户名需为 2-20 位字母 / 数字 / 下划线 / 中文',
      trigger: 'blur'
    }
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 8, max: 64, message: '密码长度需为 8-64 位', trigger: 'blur' }
  ],
  confirm: [
    { required: true, message: '请再次输入密码', trigger: 'blur' },
    {
      validator: (_rule, value, callback) => {
        if (value !== form.password) callback(new Error('两次输入的密码不一致'))
        else callback()
      },
      trigger: 'blur'
    }
  ]
}

function resetResult() {
  status.value = 'idle'
  flagReason.value = ''
  errorMessage.value = ''
}

// 让"检测中"状态至少停留 900ms，避免秒回导致用户看不到检测反馈
const minDelay = (ms) => new Promise((r) => setTimeout(r, ms))

async function onSubmit() {
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  submitting.value = true
  status.value = 'checking'
  hintIndex.value = 0
  checkingHint.value = HINTS[0]
  hintTimer = setInterval(() => {
    hintIndex.value = (hintIndex.value + 1) % HINTS.length
    checkingHint.value = HINTS[hintIndex.value]
  }, 900)

  try {
    const data = await Promise.all([
      auth.register(form.username.trim(), form.password),
      minDelay(900)
    ])
    const user = data[0].user
    if (user.moderationStatus === 'PENDING_REVIEW') {
      status.value = 'degraded'
      setTimeout(() => router.push({ name: 'dashboard' }), 1600)
    } else {
      status.value = 'passed'
      setTimeout(() => router.push({ name: 'dashboard' }), 900)
    }
  } catch (e) {
    const data = e.response?.data || {}
    if (data.code === 'USERNAME_FLAGGED') {
      status.value = 'flagged'
      flagReason.value = data.message || '用户名包含违规内容'
    } else {
      status.value = 'error'
      errorMessage.value =
        data.message || '网络异常，请检查服务是否已启动后重试'
    }
  } finally {
    submitting.value = false
    clearInterval(hintTimer)
  }
}

onBeforeUnmount(() => clearInterval(hintTimer))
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
.field-tip {
  font-size: 12px;
  color: #909399;
  margin-top: 4px;
}
.submit-btn {
  width: 100%;
  margin-top: 4px;
}
.result-alert {
  margin-top: 16px;
}
.checking-box {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding: 48px 0;
  color: #606266;
}
.checking-title {
  font-size: 16px;
  font-weight: 600;
}
.checking-sub {
  font-size: 13px;
  color: #909399;
}
.auth-links {
  margin-top: 16px;
  font-size: 13px;
  color: #606266;
  text-align: center;
}
</style>
