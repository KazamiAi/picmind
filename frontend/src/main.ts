import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { ElButton, ElInput, ElDialog, ElPagination, ElLoading } from 'element-plus'
import 'element-plus/es/components/button/style/css'
import 'element-plus/es/components/input/style/css'
import 'element-plus/es/components/dialog/style/css'
import 'element-plus/es/components/pagination/style/css'
import 'element-plus/es/components/loading/style/css'
import 'element-plus/es/components/message/style/css'
import 'element-plus/es/components/message-box/style/css'
import './style.css'
import App from './App.vue'

createApp(App).use(createPinia()).use(ElButton).use(ElInput).use(ElDialog)
  .use(ElPagination).use(ElLoading).mount('#app')
