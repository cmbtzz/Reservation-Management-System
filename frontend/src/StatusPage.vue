<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElButton } from 'element-plus'
import 'element-plus/es/components/button/style/css'
import { api } from './api'

const loading = ref(false)
const message = ref('')
async function check() {
  loading.value = true
  try {
    await api('health')
    message.value = '服务连接正常'
  } catch {
    message.value = '暂时无法连接服务，请重试。'
  } finally {
    loading.value = false
  }
}
onMounted(check)
</script>
<template>
  <main>
    <p>校园自习室预约管理系统</p>
    <h1>服务状态</h1>
    <p role="status">{{ loading ? '正在检查连接…' : message }}</p>
    <el-button :loading="loading" @click="check">重新检查</el-button>
  </main>
</template>
<style scoped>
main { margin: 12vh auto; width: min(38rem, 92%); padding: 2rem; background: white; border: 1px solid #cbd9d3; }
h1 { font-size: 2rem; }
</style>
