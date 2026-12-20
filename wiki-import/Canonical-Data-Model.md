# Canonical data model

`Item` is the catalog entry, `Storage` is the location, and `Instance` is the stock of an item at that location, with its quantity and optional expiry date. `Product` is the normalized product lookup result, not a stored item. The OpenFoodFacts adapter maps its provider payload to `Product`; API-facing DTOs define the public contract and are distinct from the entities.

The model is canonical **within Pantrio**, not a shared schema for other services. The module also contains the repository contracts and some API DTOs today, and its persisted entities use JPA. Canonical describes ownership of the data definitions, not a claim that the module is framework-free.
