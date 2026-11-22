package rs.sova.sova_app.shopping

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import java.time.YearMonth
import java.time.ZoneId
import java.util.Date

data class ShoppingUiState(
    val loading: Boolean = true,
    val error: String? = null,
    /** Needed products, grouped by category in store order. */
    val toBuy: List<Pair<String, List<Product>>> = emptyList(),
    /** Whole catalog (filtered by search), grouped by category. */
    val catalog: List<Pair<String, List<Product>>> = emptyList(),
    val catalogEmpty: Boolean = false,
    val neededCount: Int = 0,
    val bought: List<Product> = emptyList(),
    val query: String = "",
    val trips: List<Trip> = emptyList(),
) {
    fun monthTotal(month: YearMonth): Long =
        trips.filter { YearMonth.from(it.date.toInstant().atZone(ZoneId.systemDefault())) == month }.sumOf { it.total }

    /** Prices paid for a product over time, oldest first. */
    fun priceHistory(product: Product): List<Pair<Date, Long>> =
        trips.sortedBy { it.date }.mapNotNull { trip ->
            trip.items.firstOrNull { (it.productId == product.id && product.id.isNotEmpty()) || it.name == product.name }
                ?.price?.let { trip.date to it }
        }

    /** The price paid for the same product on the trip before [trip], if any. */
    fun previousPrice(trip: Trip, item: TripItem): Long? =
        trips.filter { it.date < trip.date }.sortedByDescending { it.date }.firstNotNullOfOrNull { t ->
            t.items.firstOrNull { (it.productId == item.productId && item.productId.isNotEmpty()) || it.name == item.name }?.price
        }
}

private sealed interface Load {
    data class Ok(val products: List<Product>) : Load
    data class Failed(val message: String) : Load
    data object Loading : Load
}

class ShoppingViewModel(
    private val repository: ShoppingRepository = ShoppingRepository(),
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val writeError = MutableStateFlow<String?>(null)

    private val products = repository.observeProducts()
        .map<List<Product>, Load> { Load.Ok(it) }
        .onStart { emit(Load.Loading) }
        .catch { emit(Load.Failed(it.localizedMessage ?: "Не удалось загрузить")) }

    private val trips = repository.observeTrips().onStart { emit(emptyList()) }.catch { emit(emptyList()) }

    val uiState: StateFlow<ShoppingUiState> =
        combine(products, query, writeError, trips) { load, q, writeErr, t ->
            when (load) {
                Load.Loading -> ShoppingUiState(loading = true, query = q, trips = t)
                is Load.Failed -> ShoppingUiState(loading = false, error = load.message, query = q, trips = t)
                is Load.Ok -> buildState(load.products, q, writeErr).copy(trips = t)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShoppingUiState())

    private fun buildState(all: List<Product>, q: String, writeErr: String?): ShoppingUiState {
        val needed = all.filter { it.needed }
        val toBuy = needed
            // Unbought first, then by name, so checked-off items sink to the bottom of their group.
            .sortedWith(compareBy<Product> { it.bought }.thenBy { it.name.lowercase() })
            .groupByCategory()
        val catalog = all
            .filter { q.isBlank() || it.name.contains(q.trim(), ignoreCase = true) }
            .sortedBy { it.name.lowercase() }
            .groupByCategory()
        return ShoppingUiState(
            loading = false,
            error = writeErr,
            toBuy = toBuy,
            catalog = catalog,
            catalogEmpty = all.isEmpty(),
            neededCount = needed.count { !it.bought },
            bought = needed.filter { it.bought },
            query = q,
        )
    }

    private fun List<Product>.groupByCategory(): List<Pair<String, List<Product>>> =
        groupBy { it.category }.toList().sortedBy { Categories.order(it.first) }

    fun setQuery(text: String) { query.value = text }
    fun dismissError() { writeError.value = null }

    fun toggleNeeded(p: Product) =
        repository.update(p.id, "needed" to !p.needed, "bought" to false).reportFailure()

    fun toggleBought(p: Product) = repository.update(p.id, "bought" to !p.bought).reportFailure()

    fun save(p: Product) {
        if (p.name.isBlank()) return
        repository.save(p).reportFailure()
    }

    fun delete(p: Product) = repository.delete(p.id).reportFailure()

    /** [prices] = productId → price in dinars (null = unknown). [total] = receipt total. */
    fun finishTrip(prices: Map<String, Long?>, total: Long, by: String) {
        val bought = uiState.value.bought
        if (bought.isEmpty()) return
        repository.finishTrip(bought.map { it to prices[it.id] }, total, by).reportFailure()
    }

    fun deleteTrip(trip: Trip) = repository.deleteTrip(trip.id).reportFailure()

    fun addDefaultProducts() = repository.addAll(defaultProducts).reportFailure()

    private fun Task<*>.reportFailure() {
        addOnFailureListener { writeError.value = it.localizedMessage ?: "Не удалось сохранить" }
    }
}
