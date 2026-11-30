from abc import ABC, abstractmethod


class ToolProvider(ABC):
    """Абстракция источника инструментов (ISP: только то, что нужно агенту)."""

    @abstractmethod
    def schemas(self) -> list[dict]: ...

    @abstractmethod
    async def call(self, name: str, args: dict) -> str: ...
