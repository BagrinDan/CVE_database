import asyncio
import os

from dotenv import load_dotenv
from mcp import StdioServerParameters

from client.agent import ChatAgent
from client.cli import ConsoleChat
from client.config import Settings
from client.llm import OllamaLLM
from client.tools import McpToolProvider
from helper.system_prompt import system_prompt


load_dotenv(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".env"))


async def main() -> None:
    """Composition root: единственное место, где собираются конкретные классы."""
    cfg = Settings()
    params = StdioServerParameters(
        command=cfg.server_command,
        args=[cfg.server_script],
        env={**os.environ},  # пробрасываем PROXY_URL и прочее
    )

    async with McpToolProvider(params) as tools:
        print(f"Модель: {cfg.model} | инструменты: {', '.join(tools.names)}")
        agent = ChatAgent(OllamaLLM(cfg.model), tools, system_prompt(), cfg.max_tool_rounds)
        await ConsoleChat(agent, cfg.model).run()


if __name__ == "__main__":
    asyncio.run(main())
