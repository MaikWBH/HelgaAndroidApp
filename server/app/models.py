from typing import Annotated, List, Optional

from pydantic import BaseModel, Field, StringConstraints

# Eingabe-Limits (Phase 4, S10): kurze Namen, lange Freitexte und Listen sind begrenzt.
ShortText = Annotated[str, StringConstraints(max_length=200)]
LongText = Annotated[str, StringConstraints(max_length=4000)]
ReceiptText = Annotated[str, StringConstraints(max_length=500)]  # Bon-Archiv (Phase 8, B3-S1)
ReceiptId = Annotated[str, StringConstraints(max_length=64)]
TagList = Annotated[List[ShortText], Field(max_length=300)]


class SyncRecord(BaseModel):
    id: str
    updated_at: int
    deleted: int = 0


class RecipeRecord(SyncRecord):
    slug: str = ""
    name: str = ""
    description: str = ""
    recipe_yield: str = ""
    prep_time: str = ""
    cook_time: str = ""
    total_time: str = ""
    image_path: str = ""
    source_url: str = ""
    rating: int = 0
    protein_type: str = ""
    effort: str = ""
    cuisine: str = ""
    meal_type: str = ""
    meal_slot: str = "other"
    season_fit: str = ""
    nutrition_kcal: float = 0.0
    nutrition_protein: float = 0.0
    nutrition_fat: float = 0.0
    nutrition_carbs: float = 0.0
    nutrition_nutri_score: str = ""
    nutrition_source: str = ""
    created_at: int = 0
    last_servings: int = 0
    # sync A9: fehlen sie in einem Push (alte App), behält der Server seinen Wert.
    is_favorite: int = 0
    personal_notes: str = ""


class IngredientRecord(SyncRecord):
    recipe_id: str
    position: int = 0
    quantity: float = 0
    unit: str = ""
    food: str = ""
    note: str = ""
    off_barcode: str = ""


class InstructionRecord(SyncRecord):
    recipe_id: str
    position: int = 0
    text: str = ""


class TagRecord(SyncRecord):
    recipe_id: str
    name: str = ""


class CategoryRecord(SyncRecord):
    recipe_id: str
    name: str = ""


class StoreRecord(SyncRecord):
    name: str = ""
    is_active: int = 0


class StoreAisleRecord(SyncRecord):
    store_id: str
    aisle_name: str = ""
    sort_order: int = 0
    category_key: str = ""


class AisleProductRecord(SyncRecord):
    aisle_name: str = ""
    product_name: str = ""
    store_id: str = ""


class ShoppingListRecord(SyncRecord):
    name: str = ""
    is_active: int = 0
    is_default_weekplan: int = 0
    is_default_recipe: int = 0


class ShoppingItemRecord(SyncRecord):
    list_id: str
    name: str = ""
    quantity: float = 1
    unit: str = ""
    aisle: str = ""
    source: str = "manual"
    is_checked: int = 0
    sort_order: int = 0
    origins: str = "[]"
    off_barcode: str = ""
    off_product_id: str = ""
    price_estimate: float = 0.0
    price_last_checked: int = 0


class ShoppingListStapleRecord(SyncRecord):
    list_id: str
    name: str = ""
    quantity: float = 1
    sort_order: int = 0


class WeekplanDayRecord(SyncRecord):
    plan_date: str = ""
    note: str = ""
    is_quick_day: int = 0
    is_guest_day: int = 0
    is_skipped: int = 0
    is_locked: int = 0
    appended_to_week: str = ""


class WeekplanRecipeRecord(SyncRecord):
    weekplan_day_id: str
    recipe_id: str
    position: int = 0
    meal_slot: str = ""
    is_locked: int = 0


class WeekplanExtraRecord(SyncRecord):
    weekplan_day_id: str
    item_text: str = ""
    position: int = 0


class WeekplanDayMarkerRecord(SyncRecord):
    name: str = ""
    color: str = ""


class WeekplanDayMarkerAssignmentRecord(SyncRecord):
    weekplan_day_id: str
    marker_id: str


class RecipeHistoryRecord(SyncRecord):
    recipe_id: str
    planned_date: str = ""
    cooked: int = 0


class RecipeFeedbackRecord(SyncRecord):
    recipe_id: str
    planned_date: str = ""
    liked: int = 0


class QuickEmojiRecord(SyncRecord):
    emoji: str = ""
    food: str = ""
    quantity: float = 1
    unit: str = ""
    sort_order: int = 0


class WeekplanSettingsRecord(SyncRecord):
    plan_days: int = 7
    shopping_day: int = 0


class WeekplanConstraintsRecord(SyncRecord):
    max_meat_per_week: int = 3
    min_vegetarian_per_week: int = 2
    max_repeat_days: int = 14


class MonthlyBudgetRecord(SyncRecord):
    amount: float = 0.0
    warn_threshold: float = 0.8


class OffProductRecord(SyncRecord):
    barcode: str = ""
    name: str = ""
    brand: str = ""
    categories: str = "[]"
    kcal_per_unit: float = 0.0
    proteins: float = 0.0
    fats: float = 0.0
    carbs: float = 0.0
    nutri_score: str = ""
    nova: int = 0
    eco_score: str = ""
    allergenes: str = "[]"
    additives: str = "[]"
    is_organic: int = 0
    vegan: int = 0
    vegetarian: int = 0
    image_path: str = ""
    is_favorite: int = 0
    package_grams: float = 0.0
    package_grams_manual: int = 0


class ReceiptRecord(SyncRecord):
    store_id: str = ""
    store_name: str = ""
    shopping_list_id: str = ""
    purchase_date: int = 0
    total_amount: float = 0.0
    currency: str = "EUR"
    image_path: str = ""
    # local_image_uri wird NICHT synchronisiert (gerätelokaler Pfad) – siehe sync.py.
    raw_ocr_text: str = ""
    status: str = "scanned"


class ReceiptItemRecord(SyncRecord):
    receipt_id: str
    position: int = 0
    raw_text: str = ""
    name: str = ""
    quantity: float = 1.0
    unit_price: float = 0.0
    total_price: float = 0.0
    matched_shopping_item_id: str = ""
    match_status: str = ""


# ── Sync-Payload ────────────────────────────────────────────────────────────

class SyncPayload(BaseModel):
    recipes: List[RecipeRecord] = []
    recipe_ingredients: List[IngredientRecord] = []
    recipe_instructions: List[InstructionRecord] = []
    recipe_tags: List[TagRecord] = []
    recipe_categories: List[CategoryRecord] = []
    stores: List[StoreRecord] = []
    store_aisles: List[StoreAisleRecord] = []
    aisle_products: List[AisleProductRecord] = []
    shopping_lists: List[ShoppingListRecord] = []
    shopping_items: List[ShoppingItemRecord] = []
    shopping_list_staples: List[ShoppingListStapleRecord] = []
    weekplan_days: List[WeekplanDayRecord] = []
    weekplan_recipes: List[WeekplanRecipeRecord] = []
    weekplan_extras: List[WeekplanExtraRecord] = []
    recipe_history: List[RecipeHistoryRecord] = []
    recipe_feedback: List[RecipeFeedbackRecord] = []
    quick_emojis: List[QuickEmojiRecord] = []
    weekplan_settings: List[WeekplanSettingsRecord] = []
    weekplan_constraints: List[WeekplanConstraintsRecord] = []
    off_products: List[OffProductRecord] = []
    receipts: List[ReceiptRecord] = []
    receipt_items: List[ReceiptItemRecord] = []
    monthly_budgets: List[MonthlyBudgetRecord] = []
    weekplan_day_markers: List[WeekplanDayMarkerRecord] = []
    weekplan_day_marker_assignments: List[WeekplanDayMarkerAssignmentRecord] = []


# Fähigkeiten dieses Servers, die die App beim Pull abfragt. "recipe_extras" (sync A9):
# Favorit und persönliche Notizen werden gesynct.
SERVER_FEATURES = ["recipe_extras"]


class SyncPullResponse(SyncPayload):
    server_ts: int
    features: List[str] = Field(default_factory=lambda: list(SERVER_FEATURES))


class SyncPushRequest(SyncPayload):
    client_ts: int = 0


# ── KI-Requests ─────────────────────────────────────────────────────────────

class AiGenerateRequest(BaseModel):
    prompt: LongText
    available_tags: TagList = []
    custom_instructions: Optional[LongText] = None
    exclude_allergens: List[ShortText] = Field(default=[], max_length=50)


class AiRemixRequest(BaseModel):
    recipe_name: ShortText
    recipe_description: LongText = ""
    recipe_ingredients: List[ShortText] = Field(default=[], max_length=200)
    recipe_instructions: List[LongText] = Field(default=[], max_length=100)
    remix_prompt: LongText
    available_tags: TagList = []
    exclude_allergens: List[ShortText] = Field(default=[], max_length=50)


class AiClassifyRequest(BaseModel):
    name: ShortText
    description: LongText = ""
    tags: List[ShortText] = Field(default=[], max_length=100)
    ingredients: List[ShortText] = Field(default=[], max_length=200)


class AiNutritionRequest(BaseModel):
    name: ShortText
    description: LongText = ""
    # Zutaten als Freitext-Zeilen ("200g Mehl"), bereits auf die Nährwert-Basis
    # von `portions` Portionen skaliert (siehe NUTRITION_BASELINE_PORTIONS).
    ingredients: List[ShortText] = Field(default=[], max_length=200)
    portions: int = Field(default=4, ge=1, le=100)


class AiUrlImportRequest(BaseModel):
    url: str = Field(max_length=2048)


class AiPhotoImage(BaseModel):
    image_base64: str
    mime_type: str = "image/jpeg"


class AiPhotoImportRequest(BaseModel):
    # 1–3 Fotos eines Rezepts, in Lesereihenfolge.
    images: List[AiPhotoImage] = Field(min_length=1, max_length=3)


class ImportedIngredient(BaseModel):
    food: str = ""
    quantity: float = 0.0
    unit: str = ""
    note: str = ""


class ImportedInstruction(BaseModel):
    text: str = ""


class AiImportResponse(BaseModel):
    name: str = ""
    description: str = ""
    recipe_yield: str = ""
    prep_time: str = ""
    cook_time: str = ""
    total_time: str = ""
    cuisine: str = ""
    meal_slot: str = "other"
    effort: str = ""
    protein_type: str = ""
    season_fit: str = ""
    source_url: str = ""
    image_url: str = ""
    ingredients: List[ImportedIngredient] = []
    instructions: List[ImportedInstruction] = []
    tags: List[str] = []


# ── OFF-Lookups ──────────────────────────────────────────────────────────────

class OffLookupBarcodeRequest(BaseModel):
    barcode: str = Field(max_length=32)


class OffLookupBarcodeResponse(OffProductRecord):
    pass


class OffSearchRequest(BaseModel):
    query: str = Field(max_length=200)
    limit: int = Field(default=5, ge=1, le=20)


class OffSearchResponse(BaseModel):
    products: List[OffProductRecord] = []


# ── Receipt Reconciliation (Phase 4) ─────────────────────────────────────────

class ReconcileShoppingItem(BaseModel):
    id: str
    name: str = ""
    quantity: float = 1.0
    unit: str = ""


class ReconcileReceiptItem(BaseModel):
    id: str
    name: str = ""
    raw_text: str = ""
    total_price: float = 0.0


class ReceiptReconcileRequest(BaseModel):
    checked_items: List[ReconcileShoppingItem] = Field(default=[], max_length=300)
    receipt_items: List[ReconcileReceiptItem] = Field(default=[], max_length=300)


class ReconcileMatch(BaseModel):
    shopping_item_id: str = ""
    receipt_item_id: str = ""


class ReceiptReconcileResponse(BaseModel):
    matches: List[ReconcileMatch] = []
    unexpected: List[str] = []
    missing: List[str] = []


# ── Receipt Parsing (KI-Vision) ──────────────────────────────────────────────
# Liest einen fotografierten Kassenbon per Vision-Modell aus. Robuster als die
# On-Device-OCR, weil das Modell Layout, Mengen und Preise direkt versteht.

class ReceiptParseRequest(BaseModel):
    # ca. 8 MiB Binärdaten als Base64
    image_base64: str = Field(max_length=11_200_000)
    mime_type: str = "image/jpeg"


class ReceiptParseItem(BaseModel):
    name: str = ""  # lesbarer Artikelname
    raw_text: str = ""  # Text wie auf dem Bon
    quantity: float = 1.0
    unit: str = ""
    unit_price: float = 0.0
    total_price: float = 0.0
    discount: float = 0.0
    is_deposit: int = 0
    category: str = ""
    confidence: float = 1.0  # 0.0–1.0, Modell-Sicherheit für diese Position


class ReceiptParseResponse(BaseModel):
    store_name: str = ""
    store_address: str = ""
    purchase_date: int = 0  # Unix-ms, 0 wenn nicht erkennbar
    purchase_day: str = ""
    purchase_time: str = ""
    total_amount: float = 0.0
    discount_total: float = 0.0
    confidence: float = 1.0  # 0.0–1.0, Gesamt-Sicherheit
    items: List[ReceiptParseItem] = []


# ── Bon-Archiv (Phase 3a): eigenes bon-weises Protokoll, siehe server-vertrag.md ─────────

class ReceiptItemIn(BaseModel):
    id: ReceiptId
    receipt_id: ReceiptId = ""
    position: int = 0
    raw_text: ReceiptText = ""
    name: ReceiptText = ""
    quantity: float = 1.0
    unit: ReceiptText = ""
    unit_price: float = 0.0
    total_price: float = 0.0
    discount: float = 0.0
    is_deposit: int = 0
    category: ReceiptText = ""
    off_barcode: ReceiptText = ""
    confidence: float = 1.0
    matched_shopping_item_id: ReceiptText = ""
    match_status: ReceiptText = ""
    updated_at: int = 0
    deleted: int = 0


class ReceiptItemOut(BaseModel):  # Antwort ohne Eingabe-Limits, damit alte Daten nie zu 500 führen
    id: str
    receipt_id: str = ""
    position: int = 0
    raw_text: str = ""
    name: str = ""
    quantity: float = 1.0
    unit: str = ""
    unit_price: float = 0.0
    total_price: float = 0.0
    discount: float = 0.0
    is_deposit: int = 0
    category: str = ""
    off_barcode: str = ""
    confidence: float = 1.0
    matched_shopping_item_id: str = ""
    match_status: str = ""
    updated_at: int = 0
    deleted: int = 0


class ReceiptIn(BaseModel):
    id: ReceiptId
    store_id: ReceiptId = ""
    store_name: ReceiptText = ""
    store_address: ReceiptText = ""
    shopping_list_id: ReceiptId = ""
    purchase_date: int = 0
    purchase_day: ReceiptText = ""
    purchase_time: ReceiptText = ""
    total_amount: float = 0.0
    discount_total: float = 0.0
    deposit_total: float = 0.0
    currency: ReceiptText = "EUR"
    status: ReceiptText = "scanned"
    source: ReceiptText = ""
    updated_at: int
    deleted: int = 0
    items: List[ReceiptItemIn] = Field(default_factory=list, max_length=500)  # immer die vollständige Positionsliste


class ReceiptOut(BaseModel):
    id: str
    store_id: str = ""
    store_name: str = ""
    store_address: str = ""
    shopping_list_id: str = ""
    purchase_date: int = 0
    purchase_day: str = ""
    purchase_time: str = ""
    total_amount: float = 0.0
    discount_total: float = 0.0
    deposit_total: float = 0.0
    currency: str = "EUR"
    image_path: str = ""
    status: str = "scanned"
    source: str = ""
    confidence: float = 1.0
    parse_status: str = "none"
    updated_at: int = 0
    deleted: int = 0
    server_seq: int = 0
    items: List[ReceiptItemOut] = []


class ReceiptListResponse(BaseModel):
    server_seq: int = 0
    receipts: List[ReceiptOut] = []


class ReceiptPutResponse(BaseModel):
    applied: bool
    receipt: ReceiptOut


class ReceiptScanResponse(BaseModel):
    parsed: bool
    receipt: ReceiptOut


class LexiconEntryOut(BaseModel):
    id: str
    store_key: str = ""
    store_name: str = ""
    raw_text: str = ""
    name: str = ""
    category: str = ""
    off_barcode: str = ""
    hits: int = 0
    updated_at: int = 0


class LexiconListResponse(BaseModel):
    entries: List[LexiconEntryOut] = []


class AggregateRow(BaseModel):
    period: str
    dimension: str
    key: str = ""
    label: str = ""
    amount: float = 0.0
    quantity: float = 0.0
    count: int = 0
    avg_unit_price: float = 0.0
    discount: float = 0.0


class AggregatesResponse(BaseModel):
    generated_at: int = 0
    rows: List[AggregateRow] = []


class CategorizeRequest(BaseModel):
    names: List[ShortText] = Field(default_factory=list, max_length=50)


class CategorizeResult(BaseModel):
    name: str = ""
    category: str = ""


class CategorizeResponse(BaseModel):
    results: List[CategorizeResult] = []
