<template>
  <div class="page">
    <el-card class="header-card">
      <div class="header-row">
        <div>
          <h2 class="title">资源访问控制 Demo</h2>
          <div class="user-line">
            当前账号：<b>{{ auth.user?.username }}</b>
            <el-tag :type="auth.isVip ? 'warning' : 'info'" size="small" class="role-tag">
              {{ auth.role }}
            </el-tag>
            <el-tag
              v-if="auth.moderationStatus === 'PENDING_REVIEW'"
              type="warning"
              size="small"
              effect="plain"
            >
              用户名待人工复核
            </el-tag>
          </div>
        </div>
        <el-button @click="onLogout">退出登录</el-button>
      </div>
    </el-card>

    <div class="cards">
      <!-- 资源 A：登录即可访问 -->
      <el-card class="resource-card">
        <template #header>
          <div class="resource-header">
            <span class="resource-name">资源 A</span>
            <el-tag type="success" size="small">登录即可访问</el-tag>
          </div>
        </template>
        <p class="desc">所有注册用户默认可以访问（后端要求：已认证）。</p>
        <el-button
          type="primary"
          :loading="aLoading"
          @click="fetchA"
        >
          {{ aData ? '重新访问' : '访问资源 A' }}
        </el-button>
        <pre v-if="aData" class="result-box">{{ aData }}</pre>
        <el-alert v-else-if="aError" type="error" :closable="false" show-icon class="result-alert">
          {{ aError }}
        </el-alert>
      </el-card>

      <!-- 资源 B：仅 VIP，后端强制校验 -->
      <el-card class="resource-card">
        <template #header>
          <div class="resource-header">
            <span class="resource-name">资源 B</span>
            <el-tag type="danger" size="small">仅 VIP · 后端强制校验</el-tag>
          </div>
        </template>
        <p class="desc">
          权限规则在后端 SecurityConfig（.hasRole("VIP")）——绕过前端直接调接口也一样被拒。
        </p>
        <el-button
          :type="auth.isVip ? 'success' : 'danger'"
          :loading="bLoading"
          @click="fetchB"
        >
          {{ bData ? '重新访问' : '访问资源 B' }}
        </el-button>

        <pre v-if="bData" class="result-box">{{ bData }}</pre>

        <!-- ★ 403 友好提示：不是裸的 403 白屏，而是解释"为什么 + 怎么办" -->
        <el-alert
          v-else-if="bForbidden"
          type="warning"
          :closable="false"
          show-icon
          class="result-alert"
        >
          <template #title>当前账号无权访问资源 B（后端返回 403）</template>
          你当前的账号角色是 <b>{{ auth.role }}</b>，默认注册账号没有 VIP 权限。
          这是后端接口层的强制校验，不是前端拦截。用测试账号
          <b>vip_demo / Vip@123456</b> 登录即可看到 VIP 内容。
        </el-alert>
        <el-alert v-else-if="bError" type="error" :closable="false" show-icon class="result-alert">
          {{ bError }}
        </el-alert>
      </el-card>
    </div>

    <el-card class="hint-card">
      <template #header>演示提示</template>
      <ul class="hint-list">
        <li>新注册账号默认角色 <b>USER</b>：访问资源 B 会收到后端的 403。</li>
        <li>测试账号 <b>vip_demo / Vip@123456</b> 角色为 <b>VIP</b>：访问资源 B 返回 200。</li>
        <li>
          也可以用 curl/Postman 直接打接口验证：
          <code>GET /api/resource-b</code>（携带 Bearer token）。
        </li>
      </ul>
    </el-card>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { fetchResourceA, fetchResourceB } from '../api/resource'
import { useAuthStore } from '../stores/auth'

const router = useRouter()
const auth = useAuthStore()

const aData = ref('')
const aLoading = ref(false)
const aError = ref('')

const bData = ref('')
const bLoading = ref(false)
const bError = ref('')
const bForbidden = ref(false)

async function fetchA() {
  aLoading.value = true
  aError.value = ''
  try {
    aData.value = JSON.stringify(await fetchResourceA(), null, 2)
  } catch (e) {
    aError.value = e.response?.data?.message || '请求资源 A 失败'
  } finally {
    aLoading.value = false
  }
}

async function fetchB() {
  bLoading.value = true
  bError.value = ''
  bForbidden.value = false
  try {
    bData.value = JSON.stringify(await fetchResourceB(), null, 2)
  } catch (e) {
    const status = e.response?.status
    if (status === 403) {
      // 403 是"预期内的拒绝"，用友好提示解释，而不是裸报错
      bForbidden.value = true
    } else {
      bError.value = e.response?.data?.message || '请求资源 B 失败'
    }
  } finally {
    bLoading.value = false
  }
}

function onLogout() {
  auth.logout()
  router.push({ name: 'login' })
}

// 进入页面自动请求：A 立即展示 200；B 对普通账号立即展示"默认被拒"的对比效果
onMounted(() => {
  fetchA()
  fetchB()
})
</script>

<style scoped>
.page {
  max-width: 920px;
  margin: 0 auto;
  padding: 24px;
}
.header-card {
  margin-bottom: 16px;
}
.header-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.title {
  margin: 0 0 6px;
}
.user-line {
  display: flex;
  align-items: center;
  gap: 8px;
  color: #606266;
}
.role-tag {
  font-weight: 600;
}
.cards {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}
@media (max-width: 720px) {
  .cards {
    grid-template-columns: 1fr;
  }
}
.resource-card {
  min-height: 260px;
}
.resource-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.resource-name {
  font-weight: 600;
}
.desc {
  color: #606266;
  font-size: 13px;
  line-height: 1.7;
}
.result-box {
  margin-top: 12px;
  padding: 12px;
  background: #f5f7fa;
  border-radius: 6px;
  font-size: 12px;
  max-height: 220px;
  overflow: auto;
}
.result-alert {
  margin-top: 12px;
}
.hint-card {
  margin-top: 16px;
}
.hint-list {
  margin: 0;
  padding-left: 20px;
  color: #606266;
  font-size: 13px;
  line-height: 1.9;
}
code {
  background: #f5f7fa;
  padding: 1px 6px;
  border-radius: 4px;
}
</style>
