import re

from mcp.server.mcpserver import MCPServer as SdkServer

from base_server import Server  # соседний файл: скрипт запускается из server/


class MCPServer(Server):
    def __init__(self):
        super().__init__()
        self.cve_pattern = re.compile(r"^CVE-\d{4}-\d{4,}$")
        self.mcp = SdkServer("cve-server")
        self.mcp.add_tool(self.get_cve)
        self.mcp.add_tool(self.get_list_of_cve, name="list_cves")

    def run(self) -> None:
        self.mcp.run()  # stdio

    # Get one CVE
    async def get_cve(self, cve_id: str) -> dict:
        """Получить одну уязвимость по CVE ID (формат CVE-YYYY-NNNN)."""
        cve_id = cve_id.strip().upper()

        if not self.cve_pattern.match(cve_id):
            return {
                "error": f"Invalid CVE id '{cve_id}'. \
                Expected format: CVE-YYYY-NNNN"
            }

        return await self.ping_instance(
            "/cve/", 
            {"id": cve_id}
        )

    # Get list of CVE's
    async def get_list_of_cve(self, offset: int = 0, limit: int = 10) -> dict:
        """Получить список CVE с пагинацией (offset, limit до 50)."""
        offset = max(0, int(offset))
        limit = min(max(1, int(limit)), 50)

        return await self.ping_instance(
            "/cves/", 
            {
                "offset": offset, 
                "limit": limit
            }
        )


if __name__ == "__main__":
    MCPServer().run()
