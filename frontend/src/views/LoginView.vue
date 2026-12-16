<template>
  <div class="login-page">
    <div class="login-shell">
      <!-- 左侧品牌视觉面板 -->
      <div class="brand-panel">
        <div class="brand-top">
          <div class="logo-row">
            <span class="logo-pill">智聘 AI</span>
            <span>高校与全行业智能招聘匹配平台</span>
          </div>
          <h1>让每一份简历<br />精准对接理想岗位</h1>
          <p class="subtitle">
            融合 Spring Boot 3、Spring AI（DeepSeek）与本地 BGE-M3 语义向量引擎，打造可解释的智能简历解析与双边人岗推荐平台。
          </p>
        </div>

        <div class="feature-list">
          <div class="feature-item">
            <div class="f-dot">01</div>
            <div>
              <div class="f-title">多格式异步简历解析 &amp; 本地隐私脱敏</div>
              <div class="f-desc">PDF / DOCX / OCR 自动抽取，手机号、邮箱、微信本地脱敏后再调用大模型</div>
            </div>
          </div>
          <div class="feature-item">
            <div class="f-dot">02</div>
            <div>
              <div class="f-title">全行业技能归一化 &amp; 多维人才画像</div>
              <div class="f-desc">240+ 全行业标准技能词典与同义词自动归一，ECharts 可视化呈现</div>
            </div>
          </div>
          <div class="feature-item">
            <div class="f-dot">03</div>
            <div>
              <div class="f-title">可解释六维推荐 &amp; STAR 简历优化</div>
              <div class="f-desc">语义向量 + 软硬约束融合评分，拒绝黑盒分数与模型幻觉</div>
            </div>
          </div>
        </div>
      </div>

      <!-- 右侧 登录/注册表单 -->
      <div class="form-panel">
        <div class="mobile-brand-bar">
          <span class="logo-pill">智聘 AI</span>
          <span>全行业智能招聘匹配平台</span>
        </div>

        <div class="tab-switch" role="tablist">
          <button type="button" :class="{ active: mode === 'login' }" @click="mode = 'login'">密码登录</button>
          <button type="button" :class="{ active: mode === 'register' }" @click="mode = 'register'">快速注册</button>
        </div>

        <el-form
          v-if="mode === 'login'"
          ref="loginFormRef"
          :model="loginForm"
          :rules="loginRules"
          label-position="top"
          @submit.prevent="doLogin"
        >
          <el-form-item label="账号" prop="username">
            <el-input v-model="loginForm.username" placeholder="请输入用户名" size="large" prefix-icon="User" />
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input
              v-model="loginForm.password"
              type="password"
              show-password
              placeholder="请输入密码"
              size="large"
              prefix-icon="Lock"
              @keyup.enter="doLogin"
            />
          </el-form-item>
          <el-button type="primary" size="large" class="submit-btn" :loading="loading" @click="doLogin">
            立即登录
          </el-button>

          <div class="demo-box">
            <div class="demo-title">快捷体验账号（默认密码 123456）</div>
            <div class="demo-btns">
              <el-button size="small" plain @click="fillDemo('student1')">学生端 (student1)</el-button>
              <el-button size="small" plain @click="fillDemo('hr_gz')">企业HR (hr_gz)</el-button>
              <el-button size="small" plain @click="fillDemo('admin')">管理员 (admin)</el-button>
            </div>
          </div>
        </el-form>

        <el-form
          v-else
          ref="regFormRef"
          :model="regForm"
          :rules="regRules"
          label-position="top"
          @submit.prevent="doRegister"
        >
          <el-form-item label="身份类型" prop="role">
            <el-radio-group v-model="regForm.role">
              <el-radio-button value="STUDENT">高校求职者</el-radio-button>
              <el-radio-button value="HR">企业招聘 HR</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-row :gutter="12">
            <el-col :xs="24" :sm="12">
              <el-form-item label="用户名" prop="username">
                <el-input v-model="regForm.username" placeholder="3-32位字母/数字/下划线" />
              </el-form-item>
            </el-col>
            <el-col :xs="24" :sm="12">
              <el-form-item label="姓名" prop="realName">
                <el-input v-model="regForm.realName" placeholder="真实姓名" />
              </el-form-item>
            </el-col>
          </el-row>
          <el-row :gutter="12">
            <el-col :xs="24" :sm="12">
              <el-form-item label="密码" prop="password">
                <el-input v-model="regForm.password" type="password" show-password placeholder="至少6位密码" />
              </el-form-item>
            </el-col>
            <el-col :xs="24" :sm="12">
              <el-form-item label="确认密码" prop="confirmPassword">
                <el-input
                  v-model="regForm.confirmPassword"
                  type="password"
                  show-password
                  placeholder="再次输入密码"
                  @keyup.enter="doRegister"
                />
              </el-form-item>
            </el-col>
          </el-row>
          <template v-if="regForm.role === 'HR'">
            <el-form-item label="企业名称" prop="companyName">
              <el-input v-model="regForm.companyName" placeholder="例如：广州星云数科有限公司" />
            </el-form-item>
            <el-row :gutter="12">
              <el-col :xs="24" :sm="12">
                <el-form-item label="所在城市">
                  <el-input v-model="regForm.companyCity" placeholder="广州" />
                </el-form-item>
              </el-col>
              <el-col :xs="24" :sm="12">
                <el-form-item label="您的职位">
                  <el-input v-model="regForm.hrTitle" placeholder="技术招聘经理" @keyup.enter="doRegister" />
                </el-form-item>
              </el-col>
            </el-row>
          </template>
          <el-button type="primary" size="large" class="submit-btn" :loading="loading" @click="doRegister">
            注册并进入系统
          </el-button>
        </el-form>

        <div class="back-home">
          <el-link type="primary" :underline="false" @click="router.push('/')">先逛逛职位广场 →</el-link>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../stores/auth'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const mode = ref('login')
const loading = ref(false)
const loginFormRef = ref(null)
const regFormRef = ref(null)

const loginForm = reactive({ username: 'student1', password: '123456' })
const regForm = reactive({
  role: 'STUDENT',
  username: '',
  realName: '',
  password: '',
  confirmPassword: '',
  companyName: '',
  companyCity: '广州',
  hrTitle: '招聘负责人'
})

const loginRules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

const regRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { min: 3, max: 32, message: '用户名长度需为 3-32 个字符', trigger: 'blur' }
  ],
  realName: [{ required: true, message: '请输入真实姓名', trigger: 'blur' }],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 64, message: '密码至少 6 位', trigger: 'blur' }
  ],
  confirmPassword: [
    { required: true, message: '请再次输入密码', trigger: 'blur' },
    {
      validator: (_rule, value, cb) => {
        if (value !== regForm.password) cb(new Error('两次输入的密码不一致'))
        else cb()
      },
      trigger: 'blur'
    }
  ],
  companyName: [
    {
      validator: (_rule, value, cb) => {
        if (regForm.role === 'HR' && (!value || !value.trim())) cb(new Error('请填写企业名称'))
        else cb()
      },
      trigger: 'blur'
    }
  ]
}

function fillDemo(username) {
  loginForm.username = username
  loginForm.password = '123456'
}

function getSafeRedirect() {
  const raw = route.query.redirect
  if (typeof raw === 'string' && raw.startsWith('/') && !raw.startsWith('//') && !raw.startsWith('/login')) {
    return raw
  }
  return ''
}

async function doLogin() {
  const valid = await loginFormRef.value?.validate().catch(() => false)
  if (!valid) return
  loading.value = true
  try {
    const user = await auth.login({
      username: loginForm.username.trim(),
      password: loginForm.password
    })
    ElMessage.success(`欢迎回来，${user.realName}`)
    const safeRedirect = getSafeRedirect()
    if (safeRedirect) {
      router.push(safeRedirect)
    } else if (user.role === 'ADMIN') {
      router.push('/admin')
    } else if (user.role === 'HR') {
      router.push('/hr-jobs')
    } else {
      router.push('/')
    }
  } finally {
    loading.value = false
  }
}

async function doRegister() {
  const valid = await regFormRef.value?.validate().catch(() => false)
  if (!valid) return
  loading.value = true
  try {
    const { confirmPassword, ...payload } = regForm
    const user = await auth.register(payload)
    ElMessage.success('注册成功')
    router.push(user.role === 'HR' ? '/hr-jobs' : '/resume-parse')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  background: linear-gradient(135deg, #00a6a7 0%, #00bebd 45%, #e8f8f7 100%);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
}
.login-shell {
  width: 960px;
  max-width: 100%;
  background: #fff;
  border-radius: 18px;
  overflow: hidden;
  display: grid;
  grid-template-columns: 1.08fr 1fr;
  box-shadow: 0 24px 64px rgba(0, 62, 65, 0.22);
}
.brand-panel {
  background: linear-gradient(160deg, #16222a 0%, #1d3940 55%, #007f80 100%);
  color: #fff;
  padding: 44px 40px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
}
.logo-row {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 14px;
  color: #b7eceb;
}
.logo-pill {
  background: #00bebd;
  color: #fff;
  font-weight: 800;
  padding: 4px 10px;
  border-radius: 6px;
}
.brand-panel h1 {
  font-size: 30px;
  line-height: 1.35;
  margin: 22px 0 12px;
}
.subtitle {
  color: rgba(255, 255, 255, 0.78);
  font-size: 13.5px;
  line-height: 1.7;
}
.feature-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
  margin-top: 24px;
}
.feature-item {
  display: flex;
  gap: 12px;
  align-items: flex-start;
}
.f-dot {
  width: 30px;
  height: 30px;
  border-radius: 8px;
  background: rgba(0, 190, 189, 0.22);
  border: 1px solid rgba(0, 190, 189, 0.5);
  color: #5cf2f0;
  font-size: 12px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}
.f-title {
  font-size: 14px;
  font-weight: 600;
}
.f-desc {
  font-size: 12px;
  color: rgba(255, 255, 255, 0.75);
  margin-top: 2px;
}
.form-panel {
  padding: 44px 40px;
  display: flex;
  flex-direction: column;
  justify-content: center;
}
.mobile-brand-bar {
  display: none;
  align-items: center;
  gap: 10px;
  margin-bottom: 18px;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-main);
}
.tab-switch {
  display: flex;
  gap: 24px;
  margin-bottom: 24px;
  border-bottom: 1px solid var(--border-light);
}
.tab-switch button {
  background: none;
  border: none;
  padding: 0 0 12px;
  font-size: 17px;
  font-weight: 600;
  color: var(--text-muted);
  cursor: pointer;
  position: relative;
}
.tab-switch button.active {
  color: var(--text-main);
}
.tab-switch button.active::after {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  bottom: -1px;
  height: 3px;
  background: var(--brand-primary);
  border-radius: 2px;
}
.submit-btn {
  width: 100%;
  margin-top: 6px;
  font-weight: 600;
}
.demo-box {
  margin-top: 22px;
  padding: 14px;
  background: #f6f9fb;
  border-radius: 10px;
  border: 1px dashed #c8dce0;
}
.demo-title {
  font-size: 12px;
  color: var(--text-secondary);
  margin-bottom: 10px;
}
.demo-btns {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.back-home {
  margin-top: 20px;
  text-align: center;
}
@media (max-width: 820px) {
  .login-page {
    padding: 14px;
  }
  .login-shell {
    grid-template-columns: 1fr;
  }
  .brand-panel {
    display: none;
  }
  .form-panel {
    padding: 28px 20px;
  }
  .mobile-brand-bar {
    display: flex;
  }
}
</style>
