import json
from contextlib import AsyncExitStack

from mcp import ClientSession, StdioServerParameters
from mcp.client.stdio import stdio_client
from .base_tool_provider import ToolProvider


class McpToolProvider(ToolProvider):
    def __init__(self, params: StdioServerParameters):
        self._params = params
        self._stack = AsyncExitStack()
        self._session: ClientSession | None = None
        self._tools = []

    async def __aenter__(self):
        read, write = await self._stack.enter_async_context(stdio_client(self._params))
        self._session = await self._stack.enter_async_context(ClientSession(read, write))
        await self._session.initialize()
        self._tools = (await self._session.list_tools()).tools
        return self

    async def __aexit__(self, *exc):
        await self._stack.aclose()

    @property
    def names(self) -> list[str]:
        return [t.name for t in self._tools]

    def schemas(self) -> list[dict]:
        return [
            {
                "type": "function",
                "function": {
                    "name": t.name,
                    "description": t.description or "",
                    "parameters": t.input_schema,
                },
            }
            for t in self._tools
        ]

    async def call(self, name: str, args: dict) -> str:
        try:
            result = await self._session.call_tool(name, args)
            return self._to_text(result)
        except Exception as e:  # ошибку отдаём модели, а не падаем
            return json.dumps({"error": str(e)})

    @staticmethod
    def _to_text(result) -> str:
        parts = [c.text for c in result.content if getattr(c, "type", None) == "text"]
        return "\n".join(parts) if parts else json.dumps(result.model_dump(), default=str)
