<template>
  <div class="not-found-page">
    <div class="nf-card boss-card">
      <div class="nf-code">404</div>
      <h2>页面走丢了</h2>
      <p>您访问的地址不存在或无访问权限，请返回职位广场继续探索。</p>
      <div class="nf-actions">
        <el-button type="primary" @click="router.push('/')">返回职位广场</el-button>
        <el-button @click="router.back()">返回上一页</el-button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { useRouter } from 'vue-router'
const router = useRouter()
</script>

<style scoped>
.not-found-page {
  min-height: calc(100vh - 56px);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
}
.nf-card {
  max-width: 440px;
  width: 100%;
  padding: 40px 28px;
  text-align: center;
}
.nf-code {
  font-size: 64px;
  font-weight: 800;
  color: var(--brand-primary);
  line-height: 1;
}
.nf-card h2 {
  margin: 14px 0 8px;
  font-size: 20px;
}
.nf-card p {
  color: var(--text-secondary);
  font-size: 14px;
  margin-bottom: 22px;
}
.nf-actions {
  display: flex;
  justify-content: center;
  gap: 10px;
}
</style>
