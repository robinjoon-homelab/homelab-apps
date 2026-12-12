package architecturefixtures.contexts.bad.inventory;

import architecturefixtures.contexts.bad.ordering.OrderQuery;

public interface StockQuery {
    OrderQuery order();
}
