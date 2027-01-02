package com.laptopstore.checkout.delivery;

import java.time.Clock;

/** Conservative process-local request budget, supplemented by durable Google Cloud quotas. */
public final class GoogleRequestBudget {
    private final int minuteLimit,dayLimit;
    private final Clock clock;
    private long minute=Long.MIN_VALUE,day=Long.MIN_VALUE;
    private int minuteUsed,dayUsed;
    public GoogleRequestBudget(int minuteLimit,int dayLimit,Clock clock){this.minuteLimit=minuteLimit;this.dayLimit=dayLimit;this.clock=clock;}
    public synchronized boolean reserve(int requests){
        if(requests<1||requests>minuteLimit||requests>dayLimit)return false;
        long seconds=clock.instant().getEpochSecond(),currentMinute=Math.floorDiv(seconds,60),currentDay=Math.floorDiv(seconds,86400);
        if(currentMinute>minute){minute=currentMinute;minuteUsed=0;}if(currentDay>day){day=currentDay;dayUsed=0;}
        if(minuteUsed>minuteLimit-requests||dayUsed>dayLimit-requests)return false;
        minuteUsed+=requests;dayUsed+=requests;return true;
    }
}
