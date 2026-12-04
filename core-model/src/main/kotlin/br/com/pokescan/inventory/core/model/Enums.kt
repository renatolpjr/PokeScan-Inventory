package br.com.pokescan.inventory.core.model

enum class Condition { NM, EX, GD, PL, HP, DMG }

enum class CardVersion { NORMAL, FOIL, HOLO, REVERSE_FOIL, FULL_ART, PROMO }

enum class ReviewStatus { AUTO_APPROVED, NEEDS_REVIEW, CONFIRMED, UNIDENTIFIED }

enum class BatchStatus { OPEN, REVIEWING, CLOSED, EXPORTED }

enum class SourceType { CAMERA, GALLERY, FOLDER }

enum class QueueStatus { PENDING, PROCESSING, DONE, FAILED, SKIPPED }

enum class CsvMode { ENXUTO, COMPLETO }

enum class PriceFormat { BR, US }

/** Qual preço do MYP Cards vai para a coluna `price` do CSV quando o preço manual está vazio. */
enum class MarketPriceField { NONE, MIN, AVG, MAX }

enum class ProductStatus { DRAFT, ACTIVE, INACTIVE }
