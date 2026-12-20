# Rate limit

The API Gateway stage throttles requests. A request over the limit receives HTTP `429`, and the clients show their usual connection error. API Gateway counts the total traffic of each method, not the traffic of each client or IP, so the limits protect the backend as a whole and slow down password guessing, but they do not block one abusive address.

| Limit | Applies to | Requests per second | Burst | Variables |
| --- | --- | --- | --- | --- |
| General | Every method of the stage | 100 | 200 | `throttling_rate_limit`, `throttling_burst_limit` |
| Sign-in | `/api/auth/patients/login` and `/api/auth/staff/login` | 5 | 10 | `login_throttling_rate_limit`, `login_throttling_burst_limit` |

The sign-in routes have their own API Gateway resources (`terraform/environments/qa/modules/ingress/rate-limiting.tf`) because the limit of a method is set by its path, and `/api/{proxy+}` is shared by all services. They keep the same ALB integration and every HTTP method, so the browser preflight still reaches `ms-auth`. Change a limit in `backend.auto.tfvars` and deploy; load tests against QA that need more than the sign-in limit must lower their login rate or raise the variable first.
