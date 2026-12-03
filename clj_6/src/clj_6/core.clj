(ns clj_6.core)

(def empty-map
  {:forward {},
   :backward {}})

(defn route 
  [route-map from to price tickets-num]
  (let [tickets (ref tickets-num :validator (fn [state] (>= state 0))),     
        orig-source-desc (or (get-in route-map [:forward from]) {}),
        orig-reverse-dest-desc (or (get-in route-map [:backward to]) {}),
        route-desc {:price price,                                          
                   :tickets tickets},
        source-desc (assoc orig-source-desc to route-desc),
        reverse-dest-desc (assoc orig-reverse-dest-desc from route-desc)]
    (-> route-map
      (assoc-in [:forward from] source-desc)
      (assoc-in [:backward to] reverse-dest-desc))))

(def transact-cnt (atom 0))
(def commit-cnt (atom 0))

(defn reset-counters! []
  (reset! transact-cnt 0)
  (reset! commit-cnt 0))

(defn restarts-cnt
  []
  (- @transact-cnt @commit-cnt))

(defn cheapest-path 
  [forward tickets-of from to]
  (loop [pq   (sorted-set [0 from])        
         dist {from 0}
         prev {}                           
         done #{}]
    (if-let [[cost node :as top] (first pq)]
      (let [pq (disj pq top)]
        (cond
          (= node to)
          (loop [n to, path (), routes ()]
            (if (= n from)
              {:price cost, :path path, :routes routes}
              (let [[p desc] (prev n)]
                (recur p (conj path n) (conj routes desc)))))

          (done node) (recur pq dist prev done)

          :else
          (let [[pq' dist' prev']
                (reduce (fn [[pq dist prev :as acc] [nxt desc]]
                          (let [c (+ cost (:price desc))]
                            (if (and (pos? (tickets-of desc))
                                     (< c (get dist nxt Long/MAX_VALUE)))
                              [(conj pq [c nxt]) (assoc dist nxt c) (assoc prev nxt [node desc])]
                              acc)))
                        [pq dist prev]
                        (get forward node))]
            (recur pq' dist' prev' (conj done node)))))
      nil)))

(defn book-tickets 
  [route-map from to]
  (if (= from to)
    {:path '(), :price 0}
    (let [result
          (dosync
            (swap! transact-cnt inc)        
            (if-let [{:keys [routes] :as found} (cheapest-path (:forward route-map)
                                                               #(deref (:tickets %))
                                                               from to)]
              (do (doseq [{:keys [tickets]} routes]
                    (alter tickets dec))
                  (select-keys found [:price :path]))
              {:error :no-tickets}))]
      (swap! commit-cnt inc)                
      result)))
  
(defn make-spec1 []
  (-> empty-map
    (route "City1" "Capital"    200 5)
    (route "Capital" "City1"    250 5)
    (route "City2" "Capital"    200 5)
    (route "Capital" "City2"    250 5)
    (route "City3" "Capital"    300 3)
    (route "Capital" "City3"    400 3)
    (route "City1" "Town1_X"    50 2)
    (route "Town1_X" "City1"    150 2)
    (route "Town1_X" "TownX_2"  50 2)
    (route "TownX_2" "Town1_X"  150 2)
    (route "Town1_X" "TownX_2"  50 2)      
    (route "TownX_2" "City2"    50 3)
    (route "City2" "TownX_2"    150 3)
    (route "City2" "Town2_3"    50 2)
    (route "Town2_3" "City2"    150 2)
    (route "Town2_3" "City3"    50 3)
    (route "City3" "Town2_3"    150 2)))

(defn booking-future [route-map from to init-delay loop-delay]
  (future 
    (Thread/sleep init-delay) 
    (loop [bookings []]
      (Thread/sleep loop-delay)
      (let [booking (book-tickets route-map from to)]
        (if (booking :error)
          bookings
          (recur (conj bookings booking)))))))

(defn print-bookings [name ft]
  (println (str name ":") (count ft) "bookings")
  (doseq [booking ft]
    (println "price:" (booking :price) "path:" (booking :path) )))

(def tuned-delays [[0 10] [0 10] [0 10]])

(defn run
  ([] (run tuned-delays))
  ([delays]
   (let [spec (make-spec1)
         _    (reset-counters!)
         [d1 d2 d3] delays
         f1 (booking-future spec "City1" "City3" (d1 0) (d1 1)),
         f2 (booking-future spec "City1" "City2" (d2 0) (d2 1)),
         f3 (booking-future spec "City2" "City3" (d3 0) (d3 1))]
     (print-bookings "City1->City3:" @f1)
     (print-bookings "City1->City2:" @f2)
     (print-bookings "City2->City3:" @f3)
     (println "Total starts:" @transact-cnt "commits:" @commit-cnt "restarts:" (restarts-cnt)))))

(defn -main
  [& args]
  (case (first args)
    "run"  (run)
    (do (binding [*out* *err*]
          (println "unknown mode:" (first args) "- use: run, tune or no argument"))
        (System/exit 1)))
  (shutdown-agents))