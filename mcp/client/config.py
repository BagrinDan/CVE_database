import os
import sys
from dataclasses import dataclass, field


@dataclass(frozen=True)
class Settings:
    model: str = field(default_factory=lambda: os.environ.get("OLLAMA_MODEL", "qwen3.5:4b"))
    
    max_tool_rounds: int = 5  # защита от зацикливания маленькой модели
    
    server_command: str = sys.executable

    server_script: str = os.path.join(
        os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "server", "mcp_server.py"
    )
