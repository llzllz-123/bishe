import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { ElLoadingDirective } from 'element-plus'
import 'element-plus/es/components/base/style/css'
import 'element-plus/es/components/message/style/css'
import 'element-plus/es/components/message-box/style/css'
import 'element-plus/es/components/loading/style/css'
import {
  ArrowDown,
  Briefcase,
  Delete,
  Edit,
  Location,
  Lock,
  Menu,
  Plus,
  Refresh,
  School,
  Search,
  Star,
  UploadFilled,
  User
} from '@element-plus/icons-vue'
import './styles/theme.css'
import App from './App.vue'
import router from './router'

const app = createApp(App)
app.use(createPinia())
app.use(router)
app.directive('loading', ElLoadingDirective)

const USED_ICONS = {
  ArrowDown,
  Briefcase,
  Delete,
  Edit,
  Location,
  Lock,
  Menu,
  Plus,
  Refresh,
  School,
  Search,
  Star,
  UploadFilled,
  User
}
for (const [key, component] of Object.entries(USED_ICONS)) {
  app.component(key, component)
}

app.mount('#app')
