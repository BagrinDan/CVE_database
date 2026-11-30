
import ollama
from .base_llm import BaseLLM


class OllamaLLM(BaseLLM):
    def __init__(self, model: str):
        self.model = model
        self._client = ollama.AsyncClient()

    async def chat(self, messages: list, tools: list[dict]):
        resp = await self._client.chat(
            model=self.model,
            messages=messages,
            tools=tools,
            think=False,  
            options={"temperature": 0},
        )
        return resp.message
