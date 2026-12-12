package architecturefixtures.contexts.bad.ordering;

import architecturefixtures.contexts.bad.inventory.StockQuery;

public interface OrderQuery {
    StockQuery stock();
}
