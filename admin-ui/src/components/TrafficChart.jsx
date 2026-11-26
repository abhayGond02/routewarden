import { useEffect, useRef, useState } from 'react'
import { formatNumber, formatTime } from '../utils/format'

// Colour pair checked for colour-blind separation and contrast.
export const SERIES = { success: '#1F8A5F', errors: '#C8501F' }

const HEIGHT = 210
const MARGIN = { top: 12, right: 6, bottom: 28, left: 36 }

function niceCeiling(value) {
  const power = 10 ** Math.floor(Math.log10(value))
  for (const step of [1, 2, 5, 10]) {
    if (step * power >= value) return Math.max(2, step * power)
  }
  return 10 * power
}

function topRoundedBar(x, y, width, height) {
  const r = Math.min(2, width / 2, height)
  return `M${x},${y + height} L${x},${y + r} Q${x},${y} ${x + r},${y} L${x + width - r},${y} Q${x + width},${y} ${x + width},${y + r} L${x + width},${y + height} Z`
}

/**
 * Requests per minute as stacked columns: successful at the bottom, errors on top.
 * Drawn at the container's real pixel width so text stays the same size on every screen.
 */
export default function TrafficChart({ points }) {
  const wrapper = useRef(null)
  const [width, setWidth] = useState(0)
  const [hover, setHover] = useState(null)

  useEffect(() => {
    const observer = new ResizeObserver(([entry]) => setWidth(Math.floor(entry.contentRect.width)))
    observer.observe(wrapper.current)
    return () => observer.disconnect()
  }, [])

  const plotWidth = Math.max(0, width - MARGIN.left - MARGIN.right)
  const plotHeight = HEIGHT - MARGIN.top - MARGIN.bottom
  const baseline = MARGIN.top + plotHeight
  const max = niceCeiling(Math.max(1, ...points.map((point) => point.requests)))
  const slot = points.length ? plotWidth / points.length : 0
  const barWidth = Math.max(2, slot - 2)
  const last = points.length - 1
  const labelEvery = plotWidth < 520 ? 30 : 15
  const scale = (value) => (value / max) * plotHeight

  return (
    <div className="chart" ref={wrapper} onMouseLeave={() => setHover(null)}>
      {width > 0 && (
        <svg width={width} height={HEIGHT} role="img" aria-label="Requests per minute over the last 60 minutes. The recent requests table lists each request.">
          {[0, max / 2, max].map((value) => {
            const y = baseline - scale(value)
            return (
              <g key={value}>
                <line x1={MARGIN.left} x2={width - MARGIN.right} y1={y} y2={y} className="chart-grid" />
                <text x={MARGIN.left - 8} y={y + 4} textAnchor="end" className="chart-axis">
                  {formatNumber(value)}
                </text>
              </g>
            )
          })}

          {points.map((point, index) => {
            const x = MARGIN.left + index * slot + (slot - barWidth) / 2
            const success = Math.max(0, point.requests - point.errors)
            const successHeight = scale(success)
            const errorHeight = scale(point.errors)
            const gap = success > 0 && point.errors > 0 ? 2 : 0
            const tooClose = index !== last && (last - index) * slot < 80
            const showLabel = (index % labelEvery === 0 && !tooClose) || index === last
            const anchor = index === 0 ? 'start' : index === last ? 'end' : 'middle'
            const labelX = anchor === 'start' ? x : anchor === 'end' ? x + barWidth : x + barWidth / 2
            return (
              <g key={point.minute}>
                {success > 0 &&
                  (point.errors > 0 ? (
                    <rect x={x} y={baseline - successHeight} width={barWidth} height={successHeight} fill={SERIES.success} />
                  ) : (
                    <path d={topRoundedBar(x, baseline - successHeight, barWidth, successHeight)} fill={SERIES.success} />
                  ))}
                {point.errors > 0 && (
                  <path d={topRoundedBar(x, baseline - successHeight - gap - errorHeight, barWidth, errorHeight)} fill={SERIES.errors} />
                )}
                {showLabel && (
                  <text x={labelX} y={HEIGHT - 8} textAnchor={anchor} className="chart-axis">
                    {formatTime(point.minute)}
                  </text>
                )}
                <rect
                  className={hover === index ? 'chart-hit chart-hit-active' : 'chart-hit'}
                  x={MARGIN.left + index * slot}
                  y={MARGIN.top}
                  width={slot}
                  height={plotHeight}
                  onMouseEnter={() => setHover(index)}
                />
              </g>
            )
          })}

          <line x1={MARGIN.left} x2={width - MARGIN.right} y1={baseline} y2={baseline} className="chart-baseline" />
        </svg>
      )}

      {hover !== null && points[hover] && (
        <div
          className="chart-tooltip"
          style={{ left: Math.min(Math.max(MARGIN.left + hover * slot + slot / 2 + 12, 8), Math.max(8, width - 176)) }}
        >
          <strong>{formatTime(points[hover].minute)}</strong>
          <span>{formatNumber(points[hover].requests)} requests</span>
          <span>
            <i style={{ background: SERIES.success }} />
            {formatNumber(points[hover].requests - points[hover].errors)} successful
          </span>
          <span>
            <i style={{ background: SERIES.errors }} />
            {formatNumber(points[hover].errors)} errors
          </span>
        </div>
      )}
    </div>
  )
}
