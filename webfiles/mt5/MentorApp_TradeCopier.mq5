//+------------------------------------------------------------------+
//|                                       MentorApp_TradeCopier.mq5  |
//|  Publishes the mentor's MT5 trades to MentorApp students' apps.  |
//|  https://mentorapp.co.za  ·  support@mentorapp.co.za             |
//+------------------------------------------------------------------+
//  How it works
//  - Every second (and right after any trade transaction) the EA compares the open positions
//    (and, if CopyPending is on, the pending orders) with what it already reported.
//  - New position  -> "open" event (market BUY/SELL). Students' apps open it as a market order.
//  - New pending   -> "open" event with BUY_LIMIT/SELL_STOP/...; the server stores it and only
//                     publishes it when the copier later reports the filled position.
//  - SL/TP change  -> "modify" event; position gone -> "close" event (informational on the server).
//  - Events are queued and retried until the server accepts them; the reported state is saved
//    to MQL5/Files so a restart or reconnect does not miss or duplicate anything (the server also
//    de-duplicates by ticket).
//  Requires: Tools > Options > Expert Advisors > "Allow WebRequest for listed URL" = https://mentorapp.co.za
//  No DLLs are used.
#property copyright "MentorApp"
#property link      "https://mentorapp.co.za"
#property version   "1.00"
#property description "Sends your trades to your MentorApp students. Paste the token from the dashboard (MT5 Copier page)."

//--- inputs
input string CopierToken          = "";                                          // Copier token (mac_...) from the dashboard
input string ApiUrl               = "https://mentorapp.co.za/api/copier/push.php"; // Push URL
input string ProductApiCode       = "";                                          // Product / channel API code (blank = token or default product)
input string SymbolMap            = "";                                          // Symbol map, e.g. XAUUSD.m=XAUUSD;US30.cash=US30
input bool   CopyPending          = false;                                       // Also report pending orders (published when filled)
input long   MagicFilter          = 0;                                           // Only copy this magic number (0 = all trades)
input bool   SendModifies         = true;                                        // Report SL/TP changes
input bool   SendCloses           = true;                                        // Report closes
input int    HeartbeatSeconds     = 60;                                          // Heartbeat interval (seconds)
input bool   SendExistingOnStart  = false;                                       // First run only: publish positions already open

#define EA_VERSION   "1.00"
#define MAX_BATCH    20
#define MAX_QUEUE    500

//--- reported state
struct KnownItem
  {
   ulong  ticket;
   bool   pending;
   string symbol;
   string type;
   double volume;
   double price;
   double sl;
   double tp;
   bool   seen;
  };

KnownItem g_known[];
string    g_queue[];
string    g_mapFrom[];
string    g_mapTo[];
bool      g_dirty        = true;
datetime  g_nextSend     = 0;
datetime  g_nextBeat     = 0;
int       g_failures     = 0;
string    g_status       = "Starting";
string    g_lastError    = "";
string    g_product      = "";
datetime  g_lastOk       = 0;
int       g_sentTotal    = 0;
string    g_stateFile    = "";

//+------------------------------------------------------------------+
int OnInit()
  {
   if(StringLen(CopierToken) < 10)
     {
      g_status = "Paste your CopierToken from the MentorApp dashboard (MT5 Copier page).";
      ShowStatus();
      Print("MentorApp copier: no token set.");
      return(INIT_PARAMETERS_INCORRECT);
     }
   ParseSymbolMap();
   g_stateFile = "MentorAppCopier_" + IntegerToString(AccountInfoInteger(ACCOUNT_LOGIN)) + ".csv";
   bool hadState = LoadState();
   if(!hadState)
     {
      // First run: treat what is already open as known, unless the user wants it published.
      Scan(!SendExistingOnStart);
      SaveState();
     }
   EventSetTimer(1);
   g_status = "Running";
   ShowStatus();
   return(INIT_SUCCEEDED);
  }

//+------------------------------------------------------------------+
void OnDeinit(const int reason)
  {
   EventKillTimer();
   SaveState();
   Comment("");
  }

//+------------------------------------------------------------------+
void OnTradeTransaction(const MqlTradeTransaction &trans,
                        const MqlTradeRequest &request,
                        const MqlTradeResult &result)
  {
   g_dirty = true;
  }

//+------------------------------------------------------------------+
void OnTimer()
  {
   static datetime lastScan = 0;
   datetime now = TimeLocal();
   if(g_dirty || now - lastScan >= 5)
     {
      g_dirty = false;
      lastScan = now;
      Scan(false);
     }
   if(ArraySize(g_queue) > 0 && now >= g_nextSend)
      Flush();
   if(now >= g_nextBeat)
     {
      Heartbeat();
      g_nextBeat = now + (HeartbeatSeconds < 15 ? 15 : HeartbeatSeconds);
     }
   ShowStatus();
  }

//+------------------------------------------------------------------+
//| Compare live positions/orders with the reported state.           |
//| silent = record without queueing events (first run).            |
//+------------------------------------------------------------------+
void Scan(bool silent)
  {
   bool changed = false;
   int n = ArraySize(g_known);
   for(int k = 0; k < n; k++)
      g_known[k].seen = false;

   //--- positions
   for(int i = PositionsTotal() - 1; i >= 0; i--)
     {
      ulong pt = PositionGetTicket(i);
      if(pt == 0 || !PositionSelectByTicket(pt))
         continue;
      if(MagicFilter != 0 && PositionGetInteger(POSITION_MAGIC) != MagicFilter)
         continue;
      ulong  id     = (ulong)PositionGetInteger(POSITION_IDENTIFIER);
      string sym    = PositionGetString(POSITION_SYMBOL);
      string type   = (PositionGetInteger(POSITION_TYPE) == POSITION_TYPE_BUY) ? "BUY" : "SELL";
      double vol    = PositionGetDouble(POSITION_VOLUME);
      double price  = PositionGetDouble(POSITION_PRICE_OPEN);
      double sl     = PositionGetDouble(POSITION_SL);
      double tp     = PositionGetDouble(POSITION_TP);
      string cmt    = PositionGetString(POSITION_COMMENT);
      long   age    = (long)(TimeTradeServer() - (datetime)PositionGetInteger(POSITION_TIME));

      int idx = FindKnown(id);
      if(idx < 0)
        {
         idx = AddKnown(id, false, sym, type, vol, price, sl, tp);
         if(!silent)
            Enqueue("open", id, sym, type, vol, price, sl, tp, cmt, age);
         changed = true;
        }
      else
         if(g_known[idx].pending)
           {
            // pending order filled -> now a market position
            g_known[idx].pending = false;
            g_known[idx].type    = type;
            g_known[idx].volume  = vol;
            g_known[idx].price   = price;
            g_known[idx].sl      = sl;
            g_known[idx].tp      = tp;
            if(!silent)
               Enqueue("open", id, sym, type, vol, price, sl, tp, cmt, age);
            changed = true;
           }
         else
            if(!SameLevel(g_known[idx].sl, sl, sym) || !SameLevel(g_known[idx].tp, tp, sym))
              {
               g_known[idx].sl = sl;
               g_known[idx].tp = tp;
               if(!silent && SendModifies)
                  Enqueue("modify", id, sym, type, vol, price, sl, tp, cmt, 0);
               changed = true;
              }
      g_known[idx].seen = true;
     }

   //--- pending orders
   if(CopyPending)
     {
      for(int j = OrdersTotal() - 1; j >= 0; j--)
        {
         ulong ot = OrderGetTicket(j);
         if(ot == 0 || !OrderSelect(ot))
            continue;
         string otype = PendingTypeStr((ENUM_ORDER_TYPE)OrderGetInteger(ORDER_TYPE));
         if(otype == "")
            continue; // market orders in flight are handled as positions
         if(MagicFilter != 0 && OrderGetInteger(ORDER_MAGIC) != MagicFilter)
            continue;
         string osym   = OrderGetString(ORDER_SYMBOL);
         double ovol   = OrderGetDouble(ORDER_VOLUME_CURRENT);
         double oprice = OrderGetDouble(ORDER_PRICE_OPEN);
         double osl    = OrderGetDouble(ORDER_SL);
         double otp    = OrderGetDouble(ORDER_TP);
         string ocmt   = OrderGetString(ORDER_COMMENT);

         int oidx = FindKnown(ot);
         if(oidx < 0)
           {
            oidx = AddKnown(ot, true, osym, otype, ovol, oprice, osl, otp);
            if(!silent)
               Enqueue("open", ot, osym, otype, ovol, oprice, osl, otp, ocmt, 0);
            changed = true;
           }
         else
            if(g_known[oidx].pending &&
               (!SameLevel(g_known[oidx].sl, osl, osym) || !SameLevel(g_known[oidx].tp, otp, osym) || !SameLevel(g_known[oidx].price, oprice, osym)))
              {
               g_known[oidx].sl = osl;
               g_known[oidx].tp = otp;
               g_known[oidx].price = oprice;
               if(!silent && SendModifies)
                  Enqueue("modify", ot, osym, otype, ovol, oprice, osl, otp, ocmt, 0);
               changed = true;
              }
         g_known[oidx].seen = true;
        }
     }

   //--- gone: closed positions / removed pending orders
   for(int r = ArraySize(g_known) - 1; r >= 0; r--)
     {
      if(g_known[r].seen)
         continue;
      if(g_known[r].pending && !CopyPending)
        {
         RemoveKnown(r);
         changed = true;
         continue;
        }
      double closePrice = g_known[r].pending ? 0.0 : ClosePrice(g_known[r].ticket);
      if(!silent && SendCloses)
         Enqueue("close", g_known[r].ticket, g_known[r].symbol, g_known[r].type, g_known[r].volume,
                 closePrice, g_known[r].sl, g_known[r].tp, "", 0);
      RemoveKnown(r);
      changed = true;
     }

   if(changed)
      SaveState();
  }

//+------------------------------------------------------------------+
string PendingTypeStr(ENUM_ORDER_TYPE t)
  {
   switch(t)
     {
      case ORDER_TYPE_BUY_LIMIT:       return("BUY_LIMIT");
      case ORDER_TYPE_SELL_LIMIT:      return("SELL_LIMIT");
      case ORDER_TYPE_BUY_STOP:        return("BUY_STOP");
      case ORDER_TYPE_SELL_STOP:       return("SELL_STOP");
      case ORDER_TYPE_BUY_STOP_LIMIT:  return("BUY_STOP_LIMIT");
      case ORDER_TYPE_SELL_STOP_LIMIT: return("SELL_STOP_LIMIT");
      default:                         return("");
     }
  }

//+------------------------------------------------------------------+
//| Price of the last closing deal of a position (0 if not found).   |
//+------------------------------------------------------------------+
double ClosePrice(ulong positionId)
  {
   if(!HistorySelectByPosition((long)positionId))
      return(0.0);
   double price = 0.0;
   int deals = HistoryDealsTotal();
   for(int i = 0; i < deals; i++)
     {
      ulong d = HistoryDealGetTicket(i);
      if(d == 0)
         continue;
      long entry = HistoryDealGetInteger(d, DEAL_ENTRY);
      if(entry == DEAL_ENTRY_OUT || entry == DEAL_ENTRY_OUT_BY || entry == DEAL_ENTRY_INOUT)
         price = HistoryDealGetDouble(d, DEAL_PRICE);
     }
   return(price);
  }

//+------------------------------------------------------------------+
bool SameLevel(double a, double b, string sym)
  {
   double pt = SymbolInfoDouble(sym, SYMBOL_POINT);
   if(pt <= 0)
      pt = 0.00001;
   return(MathAbs(a - b) < pt / 2.0);
  }

//+------------------------------------------------------------------+
int FindKnown(ulong ticket)
  {
   int n = ArraySize(g_known);
   for(int i = 0; i < n; i++)
      if(g_known[i].ticket == ticket)
         return(i);
   return(-1);
  }

//+------------------------------------------------------------------+
int AddKnown(ulong ticket, bool pending, string sym, string type, double vol, double price, double sl, double tp)
  {
   int n = ArraySize(g_known);
   ArrayResize(g_known, n + 1);
   g_known[n].ticket  = ticket;
   g_known[n].pending = pending;
   g_known[n].symbol  = sym;
   g_known[n].type    = type;
   g_known[n].volume  = vol;
   g_known[n].price   = price;
   g_known[n].sl      = sl;
   g_known[n].tp      = tp;
   g_known[n].seen    = true;
   return(n);
  }

//+------------------------------------------------------------------+
void RemoveKnown(int idx)
  {
   int n = ArraySize(g_known);
   if(idx < 0 || idx >= n)
      return;
   for(int i = idx; i < n - 1; i++)
      CopyKnown(i, i + 1);
   ArrayResize(g_known, n - 1);
  }

//+------------------------------------------------------------------+
void CopyKnown(int dst, int src)
  {
   g_known[dst].ticket  = g_known[src].ticket;
   g_known[dst].pending = g_known[src].pending;
   g_known[dst].symbol  = g_known[src].symbol;
   g_known[dst].type    = g_known[src].type;
   g_known[dst].volume  = g_known[src].volume;
   g_known[dst].price   = g_known[src].price;
   g_known[dst].sl      = g_known[src].sl;
   g_known[dst].tp      = g_known[src].tp;
   g_known[dst].seen    = g_known[src].seen;
  }

//+------------------------------------------------------------------+
//| Symbol map "FROM=TO;FROM2=TO2"                                    |
//+------------------------------------------------------------------+
void ParseSymbolMap()
  {
   ArrayResize(g_mapFrom, 0);
   ArrayResize(g_mapTo, 0);
   string pairs[];
   int cnt = StringSplit(SymbolMap, StringGetCharacter(";", 0), pairs);
   for(int i = 0; i < cnt; i++)
     {
      string kv[];
      if(StringSplit(pairs[i], StringGetCharacter("=", 0), kv) != 2)
         continue;
      string fromSym = kv[0];
      string toSym   = kv[1];
      StringTrimLeft(fromSym);
      StringTrimRight(fromSym);
      StringTrimLeft(toSym);
      StringTrimRight(toSym);
      if(fromSym == "" || toSym == "")
         continue;
      int n = ArraySize(g_mapFrom);
      ArrayResize(g_mapFrom, n + 1);
      ArrayResize(g_mapTo, n + 1);
      g_mapFrom[n] = fromSym;
      g_mapTo[n]   = toSym;
     }
  }

string MapSymbol(string sym)
  {
   int n = ArraySize(g_mapFrom);
   for(int i = 0; i < n; i++)
      if(g_mapFrom[i] == sym)
         return(g_mapTo[i]);
   return(sym);
  }

//+------------------------------------------------------------------+
string JsonEscape(string s)
  {
   string out = "";
   int len = StringLen(s);
   for(int i = 0; i < len; i++)
     {
      ushort c = StringGetCharacter(s, i);
      if(c == '"')
         out += "\\\"";
      else
         if(c == '\\')
            out += "\\\\";
         else
            if(c < 32)
               out += " ";
            else
               out += ShortToString(c);
     }
   return(out);
  }

//+------------------------------------------------------------------+
void Enqueue(string evt, ulong ticket, string sym, string type, double vol, double price,
             double sl, double tp, string cmt, long ageSeconds)
  {
   int digits = (int)SymbolInfoInteger(sym, SYMBOL_DIGITS);
   if(digits <= 0)
      digits = 5;
   string json = "{"
                 + "\"event\":\"" + evt + "\","
                 + "\"ticket\":" + IntegerToString((long)ticket) + ","
                 + "\"symbol\":\"" + JsonEscape(MapSymbol(sym)) + "\","
                 + "\"broker_symbol\":\"" + JsonEscape(sym) + "\","
                 + "\"type\":\"" + type + "\","
                 + "\"volume\":" + DoubleToString(vol, 2) + ","
                 + "\"price\":" + DoubleToString(price, digits) + ","
                 + "\"sl\":" + DoubleToString(sl, digits) + ","
                 + "\"tp\":" + DoubleToString(tp, digits) + ","
                 + "\"comment\":\"" + JsonEscape(cmt) + "\","
                 + "\"time\":\"" + TimeToString(TimeTradeServer(), TIME_DATE | TIME_SECONDS) + "\","
                 + "\"age_seconds\":" + IntegerToString(ageSeconds)
                 + "}";
   int n = ArraySize(g_queue);
   if(n >= MAX_QUEUE)
     {
      // drop the oldest event rather than grow forever
      for(int i = 0; i < n - 1; i++)
         g_queue[i] = g_queue[i + 1];
      n--;
      ArrayResize(g_queue, n);
     }
   ArrayResize(g_queue, n + 1);
   g_queue[n] = json;
   g_nextSend = 0; // send now
   PrintFormat("MentorApp copier: queued %s %s %s #%I64u", evt, type, sym, ticket);
  }

//+------------------------------------------------------------------+
//| POST JSON. Returns HTTP status (or -1) and the response body.     |
//+------------------------------------------------------------------+
int PostJson(string url, string body, string &response)
  {
   char data[];
   char result[];
   string resultHeaders;
   int len = StringToCharArray(body, data, 0, WHOLE_ARRAY, CP_UTF8);
   if(len > 0)
      ArrayResize(data, len - 1); // drop the terminating zero
   string headers = "Content-Type: application/json\r\n"
                    + "X-Copier-Token: " + CopierToken + "\r\n"
                    + "User-Agent: MentorApp-MT5-Copier/" + EA_VERSION + "\r\n";
   ResetLastError();
   int code = WebRequest("POST", url, headers, 8000, data, result, resultHeaders);
   if(code == -1)
     {
      int err = GetLastError();
      if(err == 4014)
         g_lastError = "WebRequest blocked: add https://mentorapp.co.za in Tools > Options > Expert Advisors";
      else
         g_lastError = "Network error " + IntegerToString(err);
      response = "";
      return(-1);
     }
   response = CharArrayToString(result, 0, WHOLE_ARRAY, CP_UTF8);
   return(code);
  }

//+------------------------------------------------------------------+
void Flush()
  {
   int n = ArraySize(g_queue);
   if(n > MAX_BATCH)
      n = MAX_BATCH;
   if(n <= 0)
      return;
   string events = "";
   for(int i = 0; i < n; i++)
      events += (i > 0 ? "," : "") + g_queue[i];
   string body = "{\"product_api_code\":\"" + JsonEscape(ProductApiCode) + "\",\"ea_version\":\"" + EA_VERSION
                 + "\",\"events\":[" + events + "]}";
   string resp;
   int code = PostJson(ApiUrl, body, resp);
   if(code == 200 && StringFind(resp, "\"success\":true") >= 0)
     {
      int total = ArraySize(g_queue);
      for(int j = n; j < total; j++)
         g_queue[j - n] = g_queue[j];
      ArrayResize(g_queue, total - n);
      g_failures = 0;
      g_sentTotal += n;
      g_lastOk = TimeLocal();
      g_lastError = "";
      g_status = "Running";
      if(ArraySize(g_queue) > 0)
         g_nextSend = 0;
      return;
     }
   g_failures++;
   if(code == 401)
      g_lastError = "Token rejected (revoked or wrong). Create a new token in the dashboard.";
   else
      if(code == 404)
         g_lastError = "No signal product found: set ProductApiCode or create a product.";
      else
         if(code > 0)
            g_lastError = "Server answered HTTP " + IntegerToString(code);
   int wait = 1 << (g_failures < 8 ? g_failures : 8);
   if(wait > 300)
      wait = 300;
   g_nextSend = TimeLocal() + wait;
   g_status = "Retrying in " + IntegerToString(wait) + "s";
  }

//+------------------------------------------------------------------+
void Heartbeat()
  {
   string url = ApiUrl;
   StringReplace(url, "push.php", "heartbeat.php");
   string body = "{\"product_api_code\":\"" + JsonEscape(ProductApiCode) + "\""
                 + ",\"ea_version\":\"" + EA_VERSION + "\""
                 + ",\"account\":\"" + IntegerToString(AccountInfoInteger(ACCOUNT_LOGIN)) + "\""
                 + ",\"server\":\"" + JsonEscape(AccountInfoString(ACCOUNT_SERVER)) + "\""
                 + ",\"broker\":\"" + JsonEscape(AccountInfoString(ACCOUNT_COMPANY)) + "\""
                 + ",\"positions\":" + IntegerToString(PositionsTotal())
                 + ",\"pending\":" + IntegerToString(OrdersTotal())
                 + ",\"queued\":" + IntegerToString(ArraySize(g_queue))
                 + ",\"connected\":" + (TerminalInfoInteger(TERMINAL_CONNECTED) ? "true" : "false")
                 + "}";
   string resp;
   int code = PostJson(url, body, resp);
   if(code == 200)
     {
      g_lastOk = TimeLocal();
      int p = StringFind(resp, "\"name\":\"");
      if(p >= 0)
        {
         int e = StringFind(resp, "\"", p + 8);
         if(e > p)
            g_product = StringSubstr(resp, p + 8, e - p - 8);
        }
      if(ArraySize(g_queue) == 0)
         g_lastError = "";
     }
   else
      if(code == 401)
         g_lastError = "Token rejected (revoked or wrong). Create a new token in the dashboard.";
  }

//+------------------------------------------------------------------+
//| State file: ticket;pending;symbol;type;volume;price;sl;tp        |
//+------------------------------------------------------------------+
void SaveState()
  {
   int h = FileOpen(g_stateFile, FILE_WRITE | FILE_TXT | FILE_ANSI);
   if(h == INVALID_HANDLE)
      return;
   int n = ArraySize(g_known);
   for(int i = 0; i < n; i++)
     {
      FileWriteString(h, IntegerToString((long)g_known[i].ticket) + ";" + (g_known[i].pending ? "1" : "0") + ";"
                      + g_known[i].symbol + ";" + g_known[i].type + ";" + DoubleToString(g_known[i].volume, 2) + ";"
                      + DoubleToString(g_known[i].price, 8) + ";" + DoubleToString(g_known[i].sl, 8) + ";"
                      + DoubleToString(g_known[i].tp, 8) + "\r\n");
     }
   FileClose(h);
  }

bool LoadState()
  {
   if(!FileIsExist(g_stateFile))
      return(false);
   int h = FileOpen(g_stateFile, FILE_READ | FILE_TXT | FILE_ANSI);
   if(h == INVALID_HANDLE)
      return(false);
   ArrayResize(g_known, 0);
   while(!FileIsEnding(h))
     {
      string line = FileReadString(h);
      string f[];
      if(StringSplit(line, StringGetCharacter(";", 0), f) < 8)
         continue;
      AddKnown((ulong)StringToInteger(f[0]), f[1] == "1", f[2], f[3], StringToDouble(f[4]),
               StringToDouble(f[5]), StringToDouble(f[6]), StringToDouble(f[7]));
     }
   FileClose(h);
   return(true);
  }

//+------------------------------------------------------------------+
void ShowStatus()
  {
   string s = "MentorApp Trade Copier " + EA_VERSION + "\n"
              + "Status: " + g_status + "\n"
              + "Channel: " + (g_product != "" ? g_product : (ProductApiCode != "" ? ProductApiCode : "(default product)")) + "\n"
              + "Tracking: " + IntegerToString(ArraySize(g_known)) + " · Queue: " + IntegerToString(ArraySize(g_queue))
              + " · Sent: " + IntegerToString(g_sentTotal) + "\n"
              + "Last server contact: " + (g_lastOk > 0 ? TimeToString(g_lastOk, TIME_DATE | TIME_SECONDS) : "never");
   if(g_lastError != "")
      s += "\nProblem: " + g_lastError;
   Comment(s);
  }
//+------------------------------------------------------------------+
