"""
助理的長期記憶：記住「關於使用者的事」（名字、住哪、導盲犬叫什麼）。

短期記憶不在這裡 —— 那是 App 的 `ConversationHistory`，每次隨 /route 一起送來，
後端不留對話內容。這裡只存使用者明確告訴助理、下次還要記得的事。

事實通常只有幾條到幾十條，全部放進系統提示詞最簡單，打開檔案就能檢查或手動刪除，
不需要向量資料庫。

## 存哪裡

- 沒設 `LOCATION_TABLE`（本機、Cloudflare 版）：`config.ASSISTANT_MEMORY_FILE` 的 JSON 檔，
  裡面是使用者個資，`backend/data/` 已在 .gitignore 排除
- 有設（AWS Lambda 版）：同一張 DynamoDB 表的另一筆。Lambda 的檔案系統重開就沒了，
  而且可能同時開好幾個執行個體

兩版各記各的，不會互相同步。
"""

import json
import os
import threading
from pathlib import Path

from . import config

# 記太多的話系統提示詞越來越長、回應越來越慢，超過就丟掉最舊的。
MAX_FACTS = 50


class FactStore:
    """記憶的增刪規則。實際存取由子類別的 `_load` / `_save` 決定。"""

    def __init__(self):
        # /route 跑在 threadpool，兩句話同時進來時不能互相蓋掉對方寫入的內容。
        self._lock = threading.Lock()

    def all(self) -> list[str]:
        with self._lock:
            return self._load()

    def add(self, fact: str) -> None:
        fact = fact.strip()
        if not fact:
            return
        with self._lock:
            facts = self._load()
            if fact not in facts:
                self._save((facts + [fact])[-MAX_FACTS:])

    def remove(self, keyword: str) -> list[str]:
        """刪掉包含關鍵字的事實，回傳被刪掉的內容。"""
        keyword = keyword.strip()
        if not keyword:
            return []
        with self._lock:
            facts = self._load()
            removed = [fact for fact in facts if keyword in fact]
            if removed:
                self._save([fact for fact in facts if keyword not in fact])
            return removed

    def _load(self) -> list[str]:
        raise NotImplementedError

    def _save(self, facts: list[str]) -> None:
        raise NotImplementedError


class FileFactStore(FactStore):
    """本機、Cloudflare 版：存成 JSON 檔，重開後端還在。"""

    def __init__(self, path):
        super().__init__()
        self._path = Path(path)

    def _load(self) -> list[str]:
        try:
            facts = json.loads(self._path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError):
            # 檔案不存在或壞掉，不該讓整個助理不能用，當作沒有記憶。
            return []
        return facts if isinstance(facts, list) else []

    def _save(self, facts: list[str]) -> None:
        self._path.parent.mkdir(parents=True, exist_ok=True)
        # 先寫暫存檔再換名：寫到一半當機時，舊的記憶還在。
        temp = self._path.with_suffix(".tmp")
        temp.write_text(json.dumps(facts, ensure_ascii=False, indent=2), encoding="utf-8")
        os.replace(temp, self._path)


class DynamoFactStore(FactStore):
    """
    AWS Lambda 版：存在座標那張表的另一筆（id = "assistant-facts"）。

    跟座標不同，這筆**沒有** `expires_at`：長期記憶本來就要一直留著，要刪由使用者說「忘掉」。
    """

    ITEM_ID = "assistant-facts"

    def __init__(self, table):
        super().__init__()
        self._table = table

    def _load(self) -> list[str]:
        item = self._table.get_item(Key={"id": self.ITEM_ID}, ConsistentRead=True).get("Item")
        return list(item.get("facts", [])) if item else []

    def _save(self, facts: list[str]) -> None:
        self._table.put_item(Item={"id": self.ITEM_ID, "facts": facts})


def _make_store() -> FactStore:
    if config.LOCATION_TABLE:
        import boto3  # Lambda 執行環境內建；本機沒設 LOCATION_TABLE 就不需要裝

        return DynamoFactStore(boto3.resource("dynamodb").Table(config.LOCATION_TABLE))
    return FileFactStore(config.ASSISTANT_MEMORY_FILE)


store = _make_store()
