// WAF policy for Azure Front Door in front of the App Service (SEC-10, docs/runbooks/api-edge-protection.md).
// A human applies this: `az deployment group what-if` first, then staging, then production. Agents never deploy it.
//
// Front Door Standard supports custom rules only; the Microsoft managed rule sets need Premium. The policy
// adds the managed rules only when `sku` is Premium_AzureFrontDoor, so the same file works for both tiers.

targetScope = 'resourceGroup'

@description('Policy name: letters and digits only (Front Door requirement), e.g. wafmenostaging.')
@minLength(1)
@maxLength(128)
param policyName string

@description('Must match the Front Door profile SKU the policy is attached to.')
@allowed(['Standard_AzureFrontDoor', 'Premium_AzureFrontDoor'])
param sku string = 'Standard_AzureFrontDoor'

@description('Start in Detection for one week, then switch to Prevention (runbook).')
@allowed(['Detection', 'Prevention'])
param mode string = 'Detection'

@description('Requests per client IP per minute for all paths. Front Door accepts a rate-limit threshold of 10 or more.')
@minValue(10)
param rateLimitPerMinute int = 600

@description('Requests per client IP per minute for /api/v1/auth/. Stricter than the general limit (login, sign-up, password).')
@minValue(10)
param authRateLimitPerMinute int = 60

@description('Largest request body Front Door lets through, in bytes. Keep equal to MENO_MAX_UPLOAD_SIZE (uploads).')
@minValue(1)
param maxBodyBytes int = 10485760

@description('Optional two-letter country codes allowed to call /api/v1/auth/. Empty = no geo rule.')
param authAllowedCountries array = []

param tags object = {}

var isPremium = sku == 'Premium_AzureFrontDoor'

var baseRules = [
  {
    name: 'RateLimitPerIp'
    priority: 100
    enabledState: 'Enabled'
    ruleType: 'RateLimitRule'
    rateLimitDurationInMinutes: 1
    rateLimitThreshold: rateLimitPerMinute
    action: 'Block'
    matchConditions: [
      {
        matchVariable: 'RequestUri'
        operator: 'Contains'
        negateCondition: false
        matchValue: ['/']
      }
    ]
  }
  {
    name: 'RateLimitAuthPerIp'
    priority: 110
    enabledState: 'Enabled'
    ruleType: 'RateLimitRule'
    rateLimitDurationInMinutes: 1
    rateLimitThreshold: authRateLimitPerMinute
    action: 'Block'
    matchConditions: [
      {
        matchVariable: 'RequestUri'
        operator: 'Contains'
        negateCondition: false
        matchValue: ['/api/v1/auth/']
      }
    ]
  }
  {
    name: 'BlockOversizedBody'
    priority: 120
    enabledState: 'Enabled'
    ruleType: 'MatchRule'
    action: 'Block'
    matchConditions: [
      {
        matchVariable: 'RequestHeader'
        selector: 'Content-Length'
        operator: 'GreaterThan'
        negateCondition: false
        matchValue: [string(maxBodyBytes)]
        transforms: []
      }
    ]
  }
]

var geoRule = empty(authAllowedCountries) ? [] : [
  {
    name: 'AuthAllowedCountriesOnly'
    priority: 130
    enabledState: 'Enabled'
    ruleType: 'MatchRule'
    action: 'Block'
    matchConditions: [
      {
        matchVariable: 'RequestUri'
        operator: 'Contains'
        negateCondition: false
        matchValue: ['/api/v1/auth/']
      }
      {
        matchVariable: 'SocketAddr'
        operator: 'GeoMatch'
        negateCondition: true
        matchValue: authAllowedCountries
      }
    ]
  }
]

resource policy 'Microsoft.Network/FrontDoorWebApplicationFirewallPolicies@2024-02-01' = {
  name: policyName
  location: 'global'
  tags: tags
  sku: {
    name: sku
  }
  properties: {
    policySettings: {
      enabledState: 'Enabled'
      mode: mode
      requestBodyCheck: 'Enabled'
    }
    customRules: {
      rules: concat(baseRules, geoRule)
    }
    managedRules: {
      managedRuleSets: isPremium ? [
        {
          ruleSetType: 'Microsoft_DefaultRuleSet'
          ruleSetVersion: '2.1'
          ruleSetAction: 'Block'
        }
        {
          ruleSetType: 'Microsoft_BotManagerRuleSet'
          ruleSetVersion: '1.1'
        }
      ] : []
    }
  }
}

output policyId string = policy.id
output policyName string = policy.name
