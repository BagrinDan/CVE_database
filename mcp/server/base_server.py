import os
import httpx

from abc import ABC



class Server():
    def __init__(self):
        self.timeout = 300
        self.proxy_url = os.environ["PROXY_URL"].rstrip("/")  # KeyError, если не задан

    
    async def ping_instance(self, path: str, params: dict) -> dict:
        async with httpx.AsyncClient(timeout=self.timeout) as client:
            response = await client.get(f"{self.proxy_url}{path}", params=params)

        if response.status_code != 200:
            return {
                "error": f"Proxy returned HTTP {response.status_code}",
                "body": response.text[:500]
            }

        return {
            "data": response.json(),
            "cache": response.headers.get("X-Cache", "unknown")
        }

