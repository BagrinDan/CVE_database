import json

from .base_llm import BaseLLM
from .base_tool_provider import ToolProvider


class ChatAgent:
    """Только цикл «модель ↔ инструменты». Зависимости приходят снаружи (DIP)."""

    def __init__(self, llm: BaseLLM, tools: ToolProvider, system_prompt: str, max_rounds: int):
        self._llm = llm
        self._tools = tools
        self._max_rounds = max_rounds
        self._messages: list = [{"role": "system", "content": system_prompt}]

    async def ask(self, user_text: str, on_tool_call=lambda name, args: None) -> str:
        self._messages.append({"role": "user", "content": user_text})

        for _ in range(self._max_rounds):
            msg = await self._llm.chat(self._messages, self._tools.schemas())
            self._messages.append(msg)

            if not msg.tool_calls:
                return msg.content

            for call in msg.tool_calls:
                name, args = call.function.name, dict(call.function.arguments or {})
                on_tool_call(name, args)
                text = await self._tools.call(name, args)
                self._messages.append({"role": "tool", "content": text, "tool_name": name})

        return f"[!] Модель не дала ответ за {self._max_rounds} вызовов инструментов"
