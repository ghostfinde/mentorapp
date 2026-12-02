package com.mticon.mentorapp.api.adapters

import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.switchmaterial.SwitchMaterial
import com.mticon.mentorapp.R
import com.mticon.mentorapp.models.Symbol
import com.mticon.mentorapp.api.models.Signal
import com.mticon.mentorapp.utils.SymbolsManager
import java.util.Locale

class SymbolsAdapter(
    private val symbolsManager: SymbolsManager,
    private val onSymbolClick: (Symbol, Signal?) -> Unit
) : ListAdapter<Symbol, SymbolsAdapter.SymbolViewHolder>(SymbolDiffCallback()) {

    private val TAG = "SymbolsAdapter"
    private var signalsBySymbol: Map<String, Signal> = emptyMap()

    fun submitList(symbols: List<Symbol>, signals: Map<String, Signal>) {
        signalsBySymbol = signals
        submitList(symbols)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SymbolViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_symbol, parent, false)
        return SymbolViewHolder(view)
    }

    override fun onBindViewHolder(holder: SymbolViewHolder, position: Int) {
        val symbol = getItem(position)
        val normalizedSymbolName = symbol.name.replace(" ", "").replace("_", "").uppercase()
        holder.bind(symbol, signalsBySymbol[normalizedSymbolName])
    }

    inner class SymbolViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val symbolCard: CardView = itemView.findViewById(R.id.symbol_card)
        private val symbolName: TextView = itemView.findViewById(R.id.symbol_name)
        private val signalBadge: TextView = itemView.findViewById(R.id.signal_badge)
        private val symbolInfo: TextView = itemView.findViewById(R.id.symbol_info)

        // Hidden views for compatibility
        private val symbolSwitch: SwitchMaterial = itemView.findViewById(R.id.symbol_switch)
        private val lotSizeContainer: LinearLayout = itemView.findViewById(R.id.lot_size_container)
        private val symbolLotSize: EditText = itemView.findViewById(R.id.symbol_lot_size)
        private val lotSizeRange: TextView = itemView.findViewById(R.id.lot_size_range)
        private val tradesContainer: LinearLayout = itemView.findViewById(R.id.trades_container)
        private val symbolTrades: EditText = itemView.findViewById(R.id.symbol_trades)
        private val tradesRange: TextView = itemView.findViewById(R.id.trades_range)
        private val signalIndicator: TextView = itemView.findViewById(R.id.signal_indicator)

        fun bind(symbol: Symbol, signal: Signal?) {
            Log.d(TAG, "Binding symbol: ${symbol.name}, isSelected: ${symbol.isSelected}, signalLots: ${signal?.lots}, trades: ${symbol.trades}")

            // Format symbol name for display (e.g., EURUSD -> EUR/USD)
            symbolName.text = formatSymbolForDisplay(symbol.name)

            // Get settings
            val useAllSymbols = symbolsManager.getUseAllSymbols()
            val hasSignal = signal != null

            // Show signal badge if signal exists
            signalBadge.visibility = if (hasSignal) View.VISIBLE else View.GONE

            // Update card background based on selection
            if (symbol.isSelected) {
                symbolCard.setCardBackgroundColor(0xFF00E5FF.toInt()) // Cyan for selected
                symbolName.setTextColor(0xFF000000.toInt()) // Black text on cyan

                // Show info summary when selected
                val lotSize = when {
                    useAllSymbols && hasSignal -> signal!!.lots
                    else -> symbol.lotSize
                }
                val trades = when {
                    useAllSymbols && hasSignal -> 1
                    symbol.trades > 0 -> symbol.trades
                    else -> 1
                }

                val infoText = if (hasSignal && useAllSymbols) {
                    "📡 Signal: ${String.format(Locale.US, "%.2f", lotSize)} lots"
                } else {
                    "Lot: ${String.format(Locale.US, "%.2f", lotSize)} | Trades: $trades"
                }
                symbolInfo.text = infoText
                symbolInfo.setTextColor(0xFF000000.toInt())
                symbolInfo.visibility = View.VISIBLE
            } else {
                symbolCard.setCardBackgroundColor(0xFF1A1A1A.toInt()) // Dark for unselected
                symbolName.setTextColor(0xFFFFFFFF.toInt()) // White text on dark
                symbolInfo.visibility = View.GONE
            }

            // Set click listener
            symbolCard.setOnClickListener {
                onSymbolClick(symbol, signal)
                animateCardClick(symbolCard)
            }

            // Keep compatibility data in hidden views
            symbolSwitch.isChecked = symbol.isSelected

            val lotSize = when {
                useAllSymbols && hasSignal -> signal!!.lots
                else -> symbol.lotSize
            }
            symbolLotSize.setText(lotSize.takeIf { it > 0.0 }?.let {
                String.format(Locale.US, "%.2f", it)
            } ?: "")

            val trades = when {
                useAllSymbols && hasSignal -> 1
                symbol.trades > 0 -> symbol.trades
                else -> 1
            }
            symbolTrades.setText(trades.toString())
        }

        private fun formatSymbolForDisplay(symbol: String): String {
            // Convert EURUSD to EUR/USD format
            return if (symbol.length >= 6) {
                "${symbol.substring(0, 3)}/${symbol.substring(3)}"
            } else {
                symbol
            }
        }

        private fun animateCardClick(card: CardView) {
            card.animate()
                .scaleX(0.95f)
                .scaleY(0.95f)
                .setDuration(100)
                .withEndAction {
                    card.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(100)
                        .start()
                }
                .start()
        }
    }

    class SymbolDiffCallback : DiffUtil.ItemCallback<Symbol>() {
        override fun areItemsTheSame(oldItem: Symbol, newItem: Symbol): Boolean {
            return oldItem.name == newItem.name
        }

        override fun areContentsTheSame(oldItem: Symbol, newItem: Symbol): Boolean {
            return oldItem == newItem
        }
    }
}