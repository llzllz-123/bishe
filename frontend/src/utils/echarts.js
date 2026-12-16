import * as echarts from 'echarts/core'
import { RadarChart, BarChart, PieChart, FunnelChart } from 'echarts/charts'
import {
  TooltipComponent,
  LegendComponent,
  GridComponent,
  RadarComponent,
  TitleComponent
} from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'

echarts.use([
  RadarChart,
  BarChart,
  PieChart,
  FunnelChart,
  TooltipComponent,
  LegendComponent,
  GridComponent,
  RadarComponent,
  TitleComponent,
  CanvasRenderer
])

export default echarts
