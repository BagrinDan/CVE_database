import json

from .agent import ChatAgent


class ConsoleChat:
    """Весь ввод/вывод в одном месте. Заменим на web/telegram, не трогая агента."""

    def __init__(self, agent: ChatAgent, model: str):
        self._agent = agent
        self._model = model

    @staticmethod
    def _print_tool(name: str, args: dict) -> None:
        print(f"  [tool] {name}({json.dumps(args, ensure_ascii=False)})")

    async def run(self) -> None:
        print("Пустая строка или Ctrl+C — выход.\n")
        while True:
            try:
                user = input("ты> ").strip()
            except (EOFError, KeyboardInterrupt):
                break
            if not user:
                break
            answer = await self._agent.ask(user, on_tool_call=self._print_tool)
            print(f"\n{self._model}> {answer}\n")
