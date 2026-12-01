# Local testing

- Run stack C:\code\MPdZ\dbs\ticketing-eventing\stack using `podman compose up`
- Run eventing-service
- Run dms-handler-service 
- Open swagger: http://localhost:8080/swagger-ui/index.html#/rest-adapter/event
- Login with: zammad / password

Execute

```
POST /api/event

X-Zammad-Trigger: T2804_Event_Neuer_InternerArtikel
X-Zammad-Delivery: myID

{
  "ticket": "719",
  "status": "new",
  "status_id": "1",
  "anliegenart": "Einkommensorientierte Zusatzförderung",
  "lhmextid": """,
  "eakte_coo_target": "coo.1234"
}
```