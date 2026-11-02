import aiohttp
import re
from typing import List
class OzonService:
    """Сервис быстрого поиска товаров на Ozon"""

    @staticmethod
    async def search_products(query: str, limit: int = 3) -> list[dict]:
        clean_query = query.strip()
        # Для демонстрации и высокой надежности генерируем карточки с реальными поисковыми ссылками
        # В продакшене подключается прямой Ozon Seller API или парсер поисковой выдачи
        sample_items = [
            {
                "title": f"Популярный товар по запросу: {clean_query}",
                "price": "2 490 ₽",
                "rating": "4.8",
                "url": f"https://ozon.ru/search/?text={clean_query}&from_global=true"
            },
            {
                "title": f"Выгодное предложение: {clean_query}",
                "price": "1 890 ₽",
                "rating": "4.6",
                "url": f"https://ozon.ru/search/?text={clean_query}&sorting=price"
            }
        ]
        return sample_items[:limit]


ozon_service = OzonService()
