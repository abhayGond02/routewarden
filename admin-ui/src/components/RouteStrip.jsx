import { buildTargetUrl } from '../utils/format'

/**
 * The console's signature element: a route drawn as the path a request travels.
 *
 *   /foodfast/orders/**  ─ API key ─ 5/min ─ 2 header rules ─ 2000 ms ─▶  http://orders-service/v1/orders
 *
 * Each stop is one check the gateway runs, in the order it runs them.
 */
export default function RouteStrip({ path, steps, target, vertical = false }) {
  return (
    <div className={`route-strip${vertical ? ' route-strip-vertical' : ''}`}>
      <code className="strip-end strip-source" title={path}>
        {path}
      </code>
      <ol className="strip-steps" aria-label="Checks the gateway runs, in order">
        {steps.map((step) => (
          <li key={step.label} className={step.muted ? 'strip-step strip-step-muted' : 'strip-step'} title={step.hint}>
            {step.label}
          </li>
        ))}
      </ol>
      <code className="strip-end strip-target" title={target}>
        {target}
      </code>
    </div>
  )
}

/** The checks a saved route applies, in the gateway's order. */
export function routeSteps(route) {
  const ruleCount = route.headerRules?.length ?? 0
  const steps = [
    route.apiKeyRequired
      ? { label: 'API key', hint: 'Callers must send a valid X-API-Key header' }
      : { label: 'Public', hint: 'No API key needed', muted: true },
    route.requestsPerMinute
      ? { label: `${route.requestsPerMinute}/min`, hint: 'Rate limit per client' }
      : { label: 'No limit', hint: 'No rate limit', muted: true },
  ]
  if (route.idempotencyEnabled) steps.push({ label: 'Safe retries', hint: 'Repeated POSTs with the same Idempotency-Key are answered once' })
  if (ruleCount) steps.push({ label: `${ruleCount} header ${ruleCount === 1 ? 'rule' : 'rules'}`, hint: 'Headers added or removed' })
  steps.push({ label: `${route.responseTimeoutMs} ms`, hint: 'Timeout before the gateway answers 504' })
  return steps
}

export function routeTarget(route) {
  return buildTargetUrl(route.targetBaseUrl, route.targetPathPrefix)
}
