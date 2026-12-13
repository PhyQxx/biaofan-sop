
/**
 * Vue 应用入口
 * - createApp(App)
 * - 全局注册 Element Plus（ES 模块，支持 tree-shaking）
 * - 挂载 Pinia（状态管理）
 * - 挂载 Vue Router
 * - 挂载 App 组件到 #app
 */

// 引入 Vue 3 的 createApp 函数，用于创建应用实例
import { createApp } from 'vue'
// 引入 Element Plus ES 模块（支持 tree-shaking，减小打包体积）
import ElementPlus from 'element-plus/es'
// 引入 Element Plus 的默认样式文件
import 'element-plus/dist/index.css'
// 引入中文语言包
import locale from 'element-plus/es/locale/lang/zh-cn'
// 引入路由配置
import router from './router'
// 引入 Pinia 状态管理库（Vue 3 推荐的全局状态管理方案）
import { createPinia } from 'pinia'
// 引入全局样式（设计令牌 + CSS reset）
import './style.css'
import './assets/theme.css'
// 引入共享动画
import './assets/animations.css'
// 引入根组件 App.vue
import App from './App.vue'

// 创建 Vue 应用实例
const app = createApp(App)
// 注册 Pinia 状态管理插件
app.use(createPinia())
// 注册路由插件
app.use(router)
// 注册 Element Plus UI 组件库插件（ES 模块 + 中文语言）
app.use(ElementPlus, { locale })
// 将应用挂载到 #app 元素上
app.mount('#app')
