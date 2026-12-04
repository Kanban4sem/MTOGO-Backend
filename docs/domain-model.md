# Domain Model

> [!IMPORTANT]
> This is a draft from before the project started, not a decision. It gives a shared starting point for grilling and specs. When an issue settles part of the domain, the glossary, the spec and the code win, and this diagram is updated to match.

The draft was made by Jonas and Jesper. Daniel and Dino have not approved it yet. It was moved here from `MTOGO/docs/brainstorm/domainmodel.md`. An online copy is on [mermaid.ai](https://mermaid.ai/d/4f7b7a63-16a6-4759-bc76-0d6c9b800673).

The account model is split into user (User and UserProfile), address (Address and PostalCode) and role (Role) features. The account portion is now implemented for [issue #13](specs/13-add-customer-accounts.md), with five entities and one optional profile address. The restaurant feature implements Restaurant, Menu and MenuItem for [issue #14](specs/14-show-restaurants-and-their-menus.md). The order feature implements Order, OrderLine, the OrderStatus enum and the status history for [issue #15](specs/15-place-and-pay-for-an-order.md). An order line copies the menu item's name and unit price when the order is placed. Payment is mocked and not stored. A restaurant manager accepts or rejects its restaurant's placed orders and marks accepted orders as ready, for [issue #16](https://github.com/Kanban4sem/MTOGO-Backend/issues/16). A delivery agent takes a ready order that no one has taken, which records the agent on the order, and then marks it as picked up and delivered, for [issue #17](https://github.com/Kanban4sem/MTOGO-Backend/issues/17). The DeliveryAction enum names these three actions. The delivery agent is a User with the delivery-agent role, so the DeliveryAgent and Delivery classes are not used. A customer sees their orders and each order's current status, with Danish and English status names, for [issue #18](https://github.com/Kanban4sem/MTOGO-Backend/issues/18). Each status change after Placed is an order notification: the customer reads it in the app and can mark it as read, and it is sent by SMS through a mocked SMS provider when the customer has a phone number, for [issue #27](https://github.com/Kanban4sem/MTOGO-Backend/issues/27). The remaining domains are still drafts. PostalCode stores city, code and country; Role uses CUSTOMER, RESTAURANT, DELIVERY_AGENT or ADMIN, where ADMIN was added for [issue #26](specs/26-add-a-management-dashboard.md). A restaurant manager belongs to exactly one restaurant, and a restaurant can have several restaurant managers, for [issue #52](specs/52-seed-restaurant-and-delivery-agent-users.md). Other roles, including admins, have no restaurant. A delivered order stores its commission and service fee, calculated from the commission scale that applied to its restaurant at delivery: the restaurant's own scale, or the sales tier its sales reach, for [issue #23](https://github.com/Kanban4sem/MTOGO-Backend/issues/23). Restaurant addresses remain a draft relationship.

For [issue #96](specs/96-let-restaurant-managers-manage-their-restaurant.md), the restaurant's activation records who deactivated it so only a self-deactivation can be reversed by a restaurant manager. Order acceptance is a separate setting that applies while the restaurant is active.

For [issue #97](specs/97-let-admins-deactivate-restaurants-and-contact-their-managers.md), an admin deactivation records its reasons. A support conversation belongs to one user and can concern their restaurant. Its messages come from that user or an admin. An admin can close the conversation.

```mermaid
classDiagram
direction TB

%% ######################################################
%%                    User Domain
%% ######################################################

class User {
    +Long id
    +String email
    +boolean isActive
    +String passwordHash
    +long sessionVersion
    +Role role
    +UserProfile profile
    +Restaurant restaurant
}

class UserProfile {
    +Long id
    +String firstName
    +String lastName
    +String phoneNumber
    +String preferredLanguage
    +Address address
}

class Address {
    +Long id
    +String street
    +PostalCode postalCode
    +boolean isDefault
}

class PostalCode {
    +Long id
    +String city
    +String code
    +String country
}

%% ######################################################
%%                    Business Domain
%% ######################################################

class PaymentService {
    +Long id
    +String companyName
    +String registrationNumber
    +boolean isActive
}

class Restaurant {
    +Long id
    +String name
    +boolean isAcceptingOrders
    +RestaurantActivation activation
}

class RestaurantActivation {
    <<enumeration>>
    ACTIVE
    DEACTIVATED_BY_RESTAURANT
    DEACTIVATED_BY_ADMIN
}

class RestaurantDeactivation {
    +Instant deactivatedAt
    +List~String~ reasons
}

class SupportConversation {
    +String subject
    +SupportConversationStatus status
    +Instant closedAt
}

class SupportConversationStatus {
    <<enumeration>>
    OPEN
    CLOSED
}

class SupportMessage {
    +String message
    +Instant sentAt
}

class Menu {
    +Long id
    +String name
    +String description
    +boolean isActive
    +Restaurant restaurant
}

class MenuItem {
    +Long id
    +String name
    +String description
    +BigDecimal price
    +String imageUrl
    +boolean isAvailable
    +Menu menu
}

%% ######################################################
%%                    Order Domain
%% ######################################################

class Order {
    +Long id
    +User customer
    +Restaurant restaurant
    +Address deliveryAddress
    +BigDecimal total
    +OrderChannel channel
    +OrderStatus status
    +User deliveryAgent
    +BigDecimal commission
    +BigDecimal serviceFee
    +moveTo(OrderStatus, Instant)
    +assignDeliveryAgent(User)
    +recordCommission(CommissionAmounts)
}

class OrderLine {
    +Long id
    +MenuItem menuItem
    +String name
    +Integer quantity
    +BigDecimal unitPrice
    +subtotal()
}

class OrderStatusChange {
    +Long id
    +OrderStatus status
    +Instant changedAt
    +boolean isRead
    +markRead()
}

class OrderStatus {
    <<enumeration>>
    +String danishName
    +String englishName
    PLACED
    ACCEPTED
    REJECTED
    READY
    PICKED_UP
    DELIVERED
}

class DeliveryAction {
    <<enumeration>>
    TAKE
    PICK_UP
    DELIVER
}

class OrderChannel {
    <<enumeration>>
    WEBSITE
    APP
    TELEPHONE
}

class Payment {
    <<not stored>>
    +Long id
    +BigDecimal amount
    +String paymentStatus
    +confirmPayment()
    +failPayment()
}

class CommissionScale {
    +Long id
    +Restaurant restaurant
    +BigDecimal minimumSales
    +BigDecimal serviceFee
    +calculate(BigDecimal orderTotal)
}
note for CommissionScale "Either a sales tier (minimumSales) or a restaurant's own scale (restaurant), never both.\nThe tier from 0 DKK is the default scale."

class CommissionBracket {
    +Long id
    +BigDecimal lowerLimit
    +BigDecimal ratePercent
}

%% ######################################################
%%                    Employee Domain
%% ######################################################

class Role {
    +Long id
    +RoleName name
}
note for Role "CUSTOMER, RESTAURANT, DELIVERY_AGENT or ADMIN.\nOnly a restaurant manager has a restaurant. Admins have none."

class DeliveryAgent {
    +Long id
    +String employeeNumber
    +String vehicleType
    +boolean isAvailable
}

class Delivery {
    +Long id
    +String deliveryStatus
    +assignAgent()
    +markPickedUp()
    +markDelivered()
}

class Bonus {
    +Long id
    +BigDecimal baseAmount
    +BigDecimal totalAmount
    +String bonusStatus
    +calculateBonus()
}

%% ######################################################
%%                Feedback and Complaints
%% ######################################################

class OrderFeedback {
    +Long id
    +Integer foodRating
    +Integer deliveryRating
    +Integer overallRating
    +String comment
}

class Complaints {

}

%% ######################################################
%%                    Relationships
%% ######################################################

%% Users
User "1" *-- "1" UserProfile : has
User "1" --> "0..*" Order : places
User "0..1" --> "0..*" Order : delivers
User "0..*" --> "0..1" Restaurant : handlesOrdersFor

Restaurant "1" --> "0..*" RestaurantDeactivation : hasHistory
User "1" --> "0..*" RestaurantDeactivation : recordsAsAdmin
User "1" --> "0..*" SupportConversation : owns
Restaurant "0..1" <-- "0..*" SupportConversation : concerns
User "0..1" <-- "0..*" SupportConversation : closedByAdmin
SupportConversation "1" *-- "1..*" SupportMessage : contains
User "1" --> "0..*" SupportMessage : authors

%% Menus
Restaurant "1" *-- "0..*" Menu : offers
Menu "1" *-- "0..*" MenuItem : contains

%% Orders
Restaurant "1" --> "0..*" Order : receives
Order "1" *-- "1..*" OrderLine : contains
OrderLine "0..*" --> "1" MenuItem : references
Order "0..*" --> "1" OrderStatus : hasStatus
Order "1" *-- "1..*" OrderStatusChange : history
Order "0..*" --> "1" OrderChannel : arrivedThrough

%% Payments
Order "1" --> "0..1" Payment : hasPayment

%% User roles and delivery profiles
Role "1" --> "0..*" User : assignedTo
User "1" --> "0..1" DeliveryAgent : deliveryProfile

%% Deliveries
Order "1" --> "0..1" Delivery : hasDelivery
DeliveryAgent "1" --> "0..*" Delivery : performs

%% Bonuses
Delivery "1" --> "0..1" Bonus : earns
DeliveryAgent "1" --> "0..*" Bonus : receives

%% Commissions
CommissionScale "1" *-- "1..10" CommissionBracket : contains
Restaurant "1" --> "0..1" CommissionScale : hasOwn

%% Address
Order "1" --> "1" Address : deliveredTo
Restaurant "1" --> "0..1" Address : hasA
UserProfile "1" --> "0..1" Address : hasA
Address "0..*" --> "1" PostalCode : hasA

%% Feedback
Order "1" --> "0..1" OrderFeedback : receives
User "1" --> "0..*" OrderFeedback : submits

%% Complaints
User "1" --> "0..*" Complaints : maySubmit
PaymentService "1" --> "0..*" Complaints : maySubmit
Order "0..1" --> "0..*" Complaints : mayConcern
```
