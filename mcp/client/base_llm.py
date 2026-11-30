
from abc import ABC, abstractmethod



class BaseLLM(ABC):
    """Абстракция LLM. Агент зависит от неё, а не от Ollama (DIP)."""

    @abstractmethod
    async def chat(self, messages: list, tools: list[dict]):
        """Вернуть сообщение модели (с .content и .tool_calls)."""
