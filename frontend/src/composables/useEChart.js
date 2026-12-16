import { ref, onBeforeUnmount } from 'vue'
import echarts from '../utils/echarts'

/**
 * Unified ECharts composable with automatic ResizeObserver & clean unmount disposal.
 */
export function useEChart(elRef) {
  const chart = ref(null)
  let observer = null
  let observedEl = null

  function ensureInstance() {
    const el = elRef.value
    if (!el) return null
    if (chart.value && chart.value.getDom() !== el) {
      dispose()
    }
    if (!chart.value) {
      chart.value = echarts.init(el)
    }
    if (typeof ResizeObserver !== 'undefined' && observedEl !== el) {
      if (observer) observer.disconnect()
      observer = new ResizeObserver(() => {
        if (chart.value && !chart.value.isDisposed()) {
          chart.value.resize()
        }
      })
      observer.observe(el)
      observedEl = el
    }
    return chart.value
  }

  function setOption(option, notMerge = true) {
    const inst = ensureInstance()
    if (!inst) return
    inst.setOption(option, notMerge)
  }

  function resize() {
    if (chart.value && !chart.value.isDisposed()) {
      chart.value.resize()
    }
  }

  function dispose() {
    if (observer) {
      observer.disconnect()
      observer = null
      observedEl = null
    }
    if (chart.value && !chart.value.isDisposed()) {
      chart.value.dispose()
    }
    chart.value = null
  }

  onBeforeUnmount(() => {
    dispose()
  })

  return { chart, setOption, resize, dispose }
}
