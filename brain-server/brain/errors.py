class ModelUnavailable(Exception):
    """The model provider couldn't answer (bad key, rate limit, network,
    unknown provider). Distinct from a model that answered with something
    unusable - that case is not an error, it becomes Unknown in schema.py.

    The message is short and safe to show on the phone."""
