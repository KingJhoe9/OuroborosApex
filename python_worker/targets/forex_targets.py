"""
Forex & Crypto API Targets
Public lists of financial data providers.
"""

FOREX_TARGETS = [
    "https://raw.githubusercontent.com/public-apis/public-apis/master/README.md#finance",
    "https://metals.live/api"
]

def extract_forex_endpoints(html: str) -> list:
    """Custom parser for forex specific targets if needed."""
    pass
