package mtogo.feature.order.domain;

/**
 * Which orders a delivery agent lists: the unassigned orders at any restaurant,
 * their own open orders, or their own delivered orders. An assigned order is
 * only ever Ready, PickedUp or Delivered, so the three views together hold
 * every order the agent can see.
 */
public enum DeliveryAgentOrderView
{
    UNASSIGNED, OPEN, DELIVERED
}
