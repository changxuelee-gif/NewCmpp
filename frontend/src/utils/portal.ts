import type { Router } from 'vue-router'
import type { PortalMenu } from '@/api/portal'
import { menuTarget, menuTitle } from '@/api/portal'

// 运行时门户菜单统一导航 —— 阶段9b-6 (licx 2026-12); 阶段15 对齐旧 runtime/index.ftl openPage 语义
// 对齐旧系统 /runtime/index.jhtml?nodeId= 运行时命名空间: 菜单点击在运行时门户内跳转, 始终携带当前 nodeId。
// 注意: 前端页面路由用 /runtime(对齐旧系统), 与阶段8 后端匿名发布 /portal/render 命名空间区分, 避免 Vite/Nginx 代理冲突。
//
// 阶段15 分流规则(忠实旧 openPage(url, blank, title)):
// 1) blank=true: 新标签打开(对齐旧 blank 弹出);
// 2) http(s) 外链: 默认新标签(避免跨域 iframe 被 X-Frame-Options 拦截); 显式 embed=true 走门户 iframe 容器;
// 3) 同源自定义页面(.jhtml/.html、/portal/render、显式 embed): 在门户内容区 /runtime/frame 以 iframe 打开(对齐旧 centerTabPanel.addIframe);
// 4) /runtime 开头: 门户内子路由, 补 nodeId query;
// 5) 其余内部 SPA 路由(如 /workflow/todo): router.push 复用已迁移页面(SPA 内保持登录态)。

/** 判断是否为适合 iframe 内嵌的同源自定义页面地址 */
function isEmbeddableSameOrigin(target: string): boolean {
  if (/^https?:\/\//i.test(target)) return false // 外链默认不内嵌(跨域), 由 embed 显式指定
  if (target.startsWith('/runtime/frame')) return false // 避免嵌套自身
  return /\.(jhtml|html?)(\?|#|$)/i.test(target) || target.startsWith('/portal/render') || target.startsWith('/api/')
}

/** 菜单点击统一入口 */
export function openPortalMenu(router: Router, menu: PortalMenu, nodeId: string) {
  const target = menuTarget(menu)
  if (!target) return
  const title = menuTitle(menu)

  // 1) 显式新窗口
  if (menu.blank) {
    window.open(target, '_blank', 'noopener')
    return
  }

  // 2) 外链: 显式 embed 才内嵌, 否则新标签
  if (/^https?:\/\//i.test(target)) {
    if (menu.embed) {
      router.push({
        path: '/runtime/frame',
        query: { url: target, title, nodeId }
      })
      return
    }
    window.open(target, '_blank', 'noopener')
    return
  }

  // 3) 同源自定义页面 -> 门户 iframe 容器(对齐旧多 Tab iframe)
  if (menu.embed || isEmbeddableSameOrigin(target)) {
    router.push({
      path: '/runtime/frame',
      query: { url: target, title, nodeId }
    })
    return
  }

  // 4) /runtime 门户内子路由, 补 nodeId
  if (target.startsWith('/runtime')) {
    const path = target.replace(/[?#].*$/, '') || '/runtime/home'
    router.push({ path, query: { nodeId } })
    return
  }

  // 5) 其余内部 SPA 路由
  router.push(target)
}
